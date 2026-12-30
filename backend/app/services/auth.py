"""Password hashing, JWT issuing and user registration."""

from __future__ import annotations

import asyncio
from datetime import timedelta

import bcrypt
import jwt
from sqlalchemy import or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.db import utcnow
from app.errors import conflict, unauthorized
from app.models import Profile, User
from app.schemas import LoginRequest, RegisterRequest, TokenResponse, UserOut
from app.services.embedding import profile_embedding


def hash_password(password: str, rounds: int = 12) -> str:
    return bcrypt.hashpw(password.encode("utf-8")[:72], bcrypt.gensalt(rounds)).decode("ascii")


def verify_password(password: str, password_hash: str) -> bool:
    try:
        return bcrypt.checkpw(password.encode("utf-8")[:72], password_hash.encode("ascii"))
    except ValueError:
        return False


def create_access_token(user_id: int, settings: Settings) -> str:
    now = utcnow()
    payload = {
        "sub": str(user_id),
        "iat": int(now.timestamp()),
        "exp": int((now + timedelta(minutes=settings.jwt_expire_minutes)).timestamp()),
    }
    return jwt.encode(payload, settings.jwt_secret, algorithm=settings.jwt_algorithm)


def decode_access_token(token: str, settings: Settings) -> int:
    try:
        payload = jwt.decode(token, settings.jwt_secret, algorithms=[settings.jwt_algorithm])
        return int(payload["sub"])
    except jwt.ExpiredSignatureError as exc:
        raise unauthorized("登录已过期，请重新登录", "token_expired") from exc
    except (jwt.PyJWTError, KeyError, ValueError) as exc:
        raise unauthorized("无效的登录凭证", "invalid_token") from exc


def user_out(user: User) -> UserOut:
    profile = user.profile
    avatar = (profile.avatar_url or "").strip() if profile else ""
    return UserOut(
        id=user.id,
        username=user.username or user.phone or "",
        phone=user.phone,
        nickname=profile.nickname if profile else "",
        avatar_url=avatar or None,
        onboarding_completed=bool(profile and profile.onboarding_completed),
        created_at=user.created_at,
    )


def token_response(user: User, settings: Settings) -> TokenResponse:
    out = user_out(user)
    return TokenResponse(
        access_token=create_access_token(user.id, settings),
        expires_in=settings.jwt_expire_minutes * 60,
        user_id=user.id,
        username=out.username,
        user=out,
    )


async def get_user_by_token(session: AsyncSession, token: str, settings: Settings) -> User:
    user = await session.get(User, decode_access_token(token, settings))
    if user is None or user.is_deleted:
        raise unauthorized("用户不存在，请重新登录", "user_missing")
    return user


async def register_user(session: AsyncSession, data: RegisterRequest, settings: Settings) -> User:
    conditions = []
    if data.username:
        conditions.append(User.username == data.username)
    if data.phone:
        conditions.append(User.phone == data.phone)
    existing = (await session.execute(select(User).where(or_(*conditions)))).scalars().first()
    if existing is not None:
        if data.phone and existing.phone == data.phone:
            raise conflict("该手机号已注册", "phone_taken")
        raise conflict("该用户名已被使用", "username_taken")

    password_hash = await asyncio.to_thread(hash_password, data.password, settings.bcrypt_rounds)
    nickname = (data.nickname or "").strip() or data.username or f"轻遇用户{data.phone[-4:]}"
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
    user = User(username=data.username, phone=data.phone, password_hash=password_hash, profile=profile)
    session.add(user)
    try:
        await session.flush()
    except IntegrityError as exc:
        await session.rollback()
        raise conflict("该账号已注册", "account_taken") from exc

    from app.services.seed import add_demo_likes

    if settings.demo_auto_like:
        await add_demo_likes(session, user.id)
    await session.commit()
    return user


async def authenticate(session: AsyncSession, data: LoginRequest) -> User:
    identifiers = data.identifiers
    candidates = (
        await session.execute(
            select(User)
            .where(
                User.deleted_at.is_(None),
                or_(User.username.in_(identifiers), User.phone.in_(identifiers)),
            )
            .limit(4)
        )
    ).scalars().all()
    for user in candidates:
        if user.is_deleted or not user.password_hash:
            continue
        if not user.is_demo and await asyncio.to_thread(verify_password, data.password, user.password_hash):
            return user
    raise unauthorized("账号或密码错误", "invalid_credentials")
