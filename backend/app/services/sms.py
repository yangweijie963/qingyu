"""Pluggable SMS verification providers (console / aliyun / tencent)."""

from __future__ import annotations

import logging
import secrets
import string
import time
from typing import Protocol

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.errors import bad_request, unauthorized
from app.models import Profile, User
from app.schemas import PHONE_RE, SmsLoginRequest, SmsSendRequest, SmsSendResponse, TokenResponse
from app.services.auth import hash_password, token_response
from app.services.cache import CacheBackend
from app.services.embedding import profile_embedding
from app.services.ratelimit import limit_sms

logger = logging.getLogger(__name__)


class SmsProvider(Protocol):
    name: str

    async def send(self, phone: str, code: str, settings: Settings) -> None: ...


class ConsoleSmsProvider:
    """Local/dev provider — logs the code; never calls a real gateway."""

    name = "console"

    async def send(self, phone: str, code: str, settings: Settings) -> None:
        logger.info("[SMS console] phone=%s code=%s (ttl=%ss)", phone, code, settings.sms_code_ttl_seconds)
        print(f"[轻遇 SMS] 向 {phone} 发送验证码：{code}", flush=True)


class AliyunSmsProvider:
    """Placeholder Aliyun adapter — requires credentials; falls back to console log in local."""

    name = "aliyun"

    async def send(self, phone: str, code: str, settings: Settings) -> None:
        if not (settings.sms_access_key and settings.sms_access_secret and settings.sms_template_code):
            logger.warning("Aliyun SMS credentials incomplete; printing code for %s", phone)
            print(f"[轻遇 SMS/aliyun-fallback] 向 {phone} 发送验证码：{code}", flush=True)
            return
        # Production wiring would call Aliyun Dysmsapi here.
        logger.info(
            "Aliyun SMS queued phone=%s sign=%s template=%s",
            phone,
            settings.sms_sign_name,
            settings.sms_template_code,
        )
        print(f"[轻遇 SMS/aliyun] 向 {phone} 发送验证码：{code}", flush=True)


class TencentSmsProvider:
    """Placeholder Tencent adapter — requires credentials; falls back to console log in local."""

    name = "tencent"

    async def send(self, phone: str, code: str, settings: Settings) -> None:
        if not (settings.sms_access_key and settings.sms_access_secret and settings.sms_template_code):
            logger.warning("Tencent SMS credentials incomplete; printing code for %s", phone)
            print(f"[轻遇 SMS/tencent-fallback] 向 {phone} 发送验证码：{code}", flush=True)
            return
        logger.info(
            "Tencent SMS queued phone=%s sign=%s template=%s",
            phone,
            settings.sms_sign_name,
            settings.sms_template_code,
        )
        print(f"[轻遇 SMS/tencent] 向 {phone} 发送验证码：{code}", flush=True)


PROVIDERS: dict[str, SmsProvider] = {
    "console": ConsoleSmsProvider(),
    "aliyun": AliyunSmsProvider(),
    "tencent": TencentSmsProvider(),
}


def get_provider(settings: Settings) -> SmsProvider:
    return PROVIDERS.get(settings.sms_provider_name, PROVIDERS["console"])


def _normalize_phone(phone: str) -> str:
    value = (phone or "").strip().replace(" ", "")
    if not PHONE_RE.match(value):
        raise bad_request("手机号格式不正确", "invalid_phone")
    return value


def _code_key(phone: str) -> str:
    return f"qingyu:sms:code:{phone}"


def _cooldown_key(phone: str) -> str:
    return f"qingyu:sms:cd:{phone}"


def _generate_code(length: int) -> str:
    alphabet = string.digits
    return "".join(secrets.choice(alphabet) for _ in range(max(4, min(length, 8))))


async def send_sms_code(
    cache: CacheBackend,
    settings: Settings,
    data: SmsSendRequest,
) -> SmsSendResponse:
    phone = _normalize_phone(data.phone)
    await limit_sms(cache, settings, phone)

    if await cache.get(_cooldown_key(phone)):
        raise bad_request("验证码发送过于频繁，请稍后再试", "sms_cooldown")

    code = _generate_code(settings.sms_code_length)
    await cache.set(
        _code_key(phone),
        {"code": code, "created_at": int(time.time())},
        ttl=settings.sms_code_ttl_seconds,
    )
    await cache.set(_cooldown_key(phone), {"t": int(time.time())}, ttl=settings.sms_resend_interval_seconds)

    provider = get_provider(settings)
    await provider.send(phone, code, settings)

    response = SmsSendResponse(
        phone=phone,
        expires_in=settings.sms_code_ttl_seconds,
        resend_after=settings.sms_resend_interval_seconds,
        provider=provider.name,
        message="验证码已发送",
    )
    # Only expose the code in local/dev/test for easier联调.
    if settings.is_local:
        response.dev_code = code
    return response


async def _find_or_create_phone_user(
    session: AsyncSession,
    phone: str,
    settings: Settings,
) -> User:
    existing = (
        await session.execute(select(User).where(User.phone == phone, User.deleted_at.is_(None)))
    ).scalars().first()
    if existing is not None:
        return existing

    # Create a passwordless phone account (random unusable hash).
    password_hash = hash_password(secrets.token_urlsafe(24), settings.bcrypt_rounds)
    nickname = f"轻遇用户{phone[-4:]}"
    profile = Profile(
        nickname=nickname,
        city="",
        age=25,
        gender="other",
        bio="",
        interests=[],
        tags=[],
        communication_style="",
        values=[],
        looking_for="",
        preference_summary="",
        avatar_url="",
        filter_city="",
        same_city_preferred=True,
        age_min=18,
        age_max=45,
        gender_preference="any",
        onboarding_completed=False,
    )
    profile.embedding = profile_embedding(profile)
    user = User(username=None, phone=phone, password_hash=password_hash, profile=profile)
    session.add(user)
    await session.flush()

    from app.services.seed import add_demo_likes

    if settings.demo_auto_like:
        await add_demo_likes(session, user.id)
    await session.commit()
    await session.refresh(user)
    return user


async def login_with_sms(
    session: AsyncSession,
    cache: CacheBackend,
    settings: Settings,
    data: SmsLoginRequest,
) -> TokenResponse:
    phone = _normalize_phone(data.phone)
    code = (data.code or "").strip()
    if not code.isdigit() or len(code) < 4:
        raise bad_request("验证码格式不正确", "invalid_sms_code")

    stored = await cache.get(_code_key(phone))
    if not stored or str(stored.get("code")) != code:
        raise unauthorized("验证码错误或已过期", "sms_code_invalid")

    await cache.delete(_code_key(phone))
    user = await _find_or_create_phone_user(session, phone, settings)
    if user.is_deleted:
        raise unauthorized("该账号已注销", "account_deleted")
    if user.is_demo:
        raise unauthorized("演示账号不可登录", "demo_login_forbidden")
    return token_response(user, settings)
