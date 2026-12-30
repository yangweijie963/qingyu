"""Connection registry fanning events out through the PubSub backend."""

from __future__ import annotations

import asyncio
import logging
import time
import uuid
from collections import defaultdict
from dataclasses import dataclass, field
from typing import Any

from fastapi import WebSocket

from app.services.cache import CacheBackend

logger = logging.getLogger(__name__)

CHANNEL = "qingyu:realtime"


@dataclass(eq=False)
class Connection:
    websocket: WebSocket
    user_id: int
    id: str = field(default_factory=lambda: uuid.uuid4().hex)
    lock: asyncio.Lock = field(default_factory=asyncio.Lock)

    async def send(self, event: dict[str, Any]) -> None:
        async with self.lock:
            await self.websocket.send_json(event)


class ConnectionManager:
    def __init__(self, cache: CacheBackend):
        self.cache = cache
        self._connections: dict[int, set[Connection]] = defaultdict(set)
        self._send_locks: dict[int, asyncio.Lock] = {}
        self._recent: dict[tuple[int, int, str], tuple[str, int, float]] = {}

    def send_lock(self, user_id: int) -> asyncio.Lock:
        return self._send_locks.setdefault(user_id, asyncio.Lock())

    def take_echo(self, key: tuple[int, int, str], channel: str, window: float = 5.0) -> int | None:
        """Pair an identical unkeyed message sent over both REST and WebSocket."""
        now = time.monotonic()
        for k in [k for k, (_, _, at) in self._recent.items() if now - at > window]:
            del self._recent[k]
        entry = self._recent.get(key)
        if entry is not None and entry[0] != channel:
            del self._recent[key]
            return entry[1]
        return None

    def remember(self, key: tuple[int, int, str], channel: str, message_id: int) -> None:
        self._recent[key] = (channel, message_id, time.monotonic())

    async def start(self) -> None:
        await self.cache.subscribe(CHANNEL, self._deliver)

    def register(self, websocket: WebSocket, user_id: int) -> Connection:
        conn = Connection(websocket=websocket, user_id=user_id)
        self._connections[user_id].add(conn)
        return conn

    def unregister(self, conn: Connection) -> None:
        conns = self._connections.get(conn.user_id)
        if conns is not None:
            conns.discard(conn)
            if not conns:
                self._connections.pop(conn.user_id, None)

    async def push(self, user_ids: list[int], event: dict[str, Any], exclude: str | None = None) -> None:
        try:
            await self.cache.publish(CHANNEL, {"user_ids": user_ids, "event": event, "exclude": exclude})
        except Exception:
            logger.exception("Realtime publish failed")

    async def _deliver(self, payload: dict[str, Any]) -> None:
        exclude = payload.get("exclude")
        for user_id in payload.get("user_ids", []):
            for conn in list(self._connections.get(user_id, ())):
                if conn.id == exclude:
                    continue
                try:
                    await conn.send(payload["event"])
                except Exception:
                    self.unregister(conn)
