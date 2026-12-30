"""Cache + PubSub backends: in-memory (local) and Redis (docker)."""

from __future__ import annotations

import asyncio
import contextlib
import json
import logging
import time
from collections import defaultdict
from collections.abc import Awaitable, Callable
from typing import Any, Protocol

from app.config import Settings

logger = logging.getLogger(__name__)

Handler = Callable[[dict[str, Any]], Awaitable[None]]


class CacheBackend(Protocol):
    name: str

    async def get(self, key: str) -> Any | None: ...
    async def set(self, key: str, value: Any, ttl: int | None = None) -> None: ...
    async def delete(self, key: str) -> None: ...
    async def publish(self, channel: str, payload: dict[str, Any]) -> None: ...
    async def subscribe(self, channel: str, handler: Handler) -> None: ...
    async def ping(self) -> bool: ...
    async def close(self) -> None: ...


class MemoryCache:
    name = "memory"

    def __init__(self) -> None:
        self._store: dict[str, tuple[float | None, str]] = {}
        self._handlers: dict[str, list[Handler]] = defaultdict(list)

    async def get(self, key: str) -> Any | None:
        item = self._store.get(key)
        if item is None:
            return None
        expires, raw = item
        if expires is not None and expires <= time.monotonic():
            self._store.pop(key, None)
            return None
        return json.loads(raw)

    async def set(self, key: str, value: Any, ttl: int | None = None) -> None:
        expires = time.monotonic() + ttl if ttl else None
        self._store[key] = (expires, json.dumps(value, ensure_ascii=False))
        if len(self._store) > 10_000:
            now = time.monotonic()
            for k in [k for k, (exp, _) in self._store.items() if exp is not None and exp <= now]:
                self._store.pop(k, None)

    async def delete(self, key: str) -> None:
        self._store.pop(key, None)

    async def publish(self, channel: str, payload: dict[str, Any]) -> None:
        for handler in list(self._handlers.get(channel, [])):
            await handler(payload)

    async def subscribe(self, channel: str, handler: Handler) -> None:
        self._handlers[channel].append(handler)

    async def ping(self) -> bool:
        return True

    async def close(self) -> None:
        self._store.clear()
        self._handlers.clear()


class RedisCache:
    name = "redis"

    def __init__(self, url: str) -> None:
        from redis import asyncio as aioredis

        self._redis = aioredis.from_url(url, decode_responses=True)
        self._tasks: list[asyncio.Task] = []

    async def get(self, key: str) -> Any | None:
        raw = await self._redis.get(key)
        return None if raw is None else json.loads(raw)

    async def set(self, key: str, value: Any, ttl: int | None = None) -> None:
        await self._redis.set(key, json.dumps(value, ensure_ascii=False), ex=ttl or None)

    async def delete(self, key: str) -> None:
        await self._redis.delete(key)

    async def publish(self, channel: str, payload: dict[str, Any]) -> None:
        await self._redis.publish(channel, json.dumps(payload, ensure_ascii=False))

    async def subscribe(self, channel: str, handler: Handler) -> None:
        pubsub = self._redis.pubsub()
        await pubsub.subscribe(channel)

        async def _listen() -> None:
            current = pubsub
            while True:
                try:
                    async for message in current.listen():
                        if message.get("type") != "message":
                            continue
                        try:
                            await handler(json.loads(message["data"]))
                        except Exception:  # keep the listener alive
                            logger.exception("PubSub handler failed")
                except asyncio.CancelledError:
                    with contextlib.suppress(Exception):
                        await current.aclose()
                    raise
                except Exception:
                    logger.exception("Redis PubSub connection lost; reconnecting")
                    with contextlib.suppress(Exception):
                        await current.aclose()
                    await asyncio.sleep(1)
                    current = self._redis.pubsub()
                    with contextlib.suppress(Exception):
                        await current.subscribe(channel)

        self._tasks.append(asyncio.create_task(_listen()))

    async def ping(self) -> bool:
        return bool(await self._redis.ping())

    async def close(self) -> None:
        for task in self._tasks:
            task.cancel()
            with contextlib.suppress(asyncio.CancelledError, Exception):
                await task
        self._tasks.clear()
        await self._redis.aclose()


def build_cache(settings: Settings) -> CacheBackend:
    if settings.use_redis:
        return RedisCache(settings.redis_url)
    return MemoryCache()
