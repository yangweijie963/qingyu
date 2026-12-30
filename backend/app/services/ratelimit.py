"""Simple per-key rate limiter backed by the app cache (memory or Redis)."""

from __future__ import annotations

import time

from app.config import Settings
from app.errors import AppError
from app.services.cache import CacheBackend


class RateLimited(AppError):
    def __init__(self, detail: str = "操作过于频繁，请稍后再试", code: str = "rate_limited"):
        super().__init__(429, detail, code)


async def hit(
    cache: CacheBackend,
    settings: Settings,
    *,
    key: str,
    limit: int,
    window_seconds: int = 60,
    detail: str = "操作过于频繁，请稍后再试",
) -> None:
    """Increment a sliding fixed-window counter and raise when over limit."""
    if not settings.rate_limit_enabled or limit <= 0:
        return
    now = int(time.time())
    bucket = now // window_seconds
    cache_key = f"qingyu:rl:{key}:{bucket}"
    current = await cache.get(cache_key)
    count = int(current or 0)
    if count >= limit:
        raise RateLimited(detail)
    await cache.set(cache_key, count + 1, ttl=window_seconds + 5)


async def limit_auth(cache: CacheBackend, settings: Settings, identity: str) -> None:
    await hit(
        cache,
        settings,
        key=f"auth:{identity}",
        limit=settings.rate_limit_auth_per_minute,
        detail="登录或注册过于频繁，请稍后再试",
    )


async def limit_sms(cache: CacheBackend, settings: Settings, phone: str) -> None:
    await hit(
        cache,
        settings,
        key=f"sms:{phone}",
        limit=settings.rate_limit_sms_per_minute,
        detail="验证码发送过于频繁，请稍后再试",
    )


async def limit_match(cache: CacheBackend, settings: Settings, user_id: int) -> None:
    await hit(
        cache,
        settings,
        key=f"match:{user_id}",
        limit=settings.rate_limit_match_per_minute,
        detail="匹配请求过于频繁，请稍后再试",
    )
