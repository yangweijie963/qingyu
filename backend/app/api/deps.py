"""FastAPI dependencies."""

from __future__ import annotations

from collections.abc import AsyncIterator
from dataclasses import dataclass

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.db import Database
from app.errors import unauthorized
from app.models import User
from app.services.auth import get_user_by_token
from app.services.cache import CacheBackend
from app.services.llm import LLMClient
from app.ws.manager import ConnectionManager

bearer = HTTPBearer(auto_error=False)


@dataclass
class Container:
    settings: Settings
    db: Database
    cache: CacheBackend
    llm: LLMClient
    manager: ConnectionManager


def get_container(request: Request) -> Container:
    return request.app.state.container


async def get_session(container: Container = Depends(get_container)) -> AsyncIterator[AsyncSession]:
    async with container.db.sessionmaker() as session:
        yield session


async def get_current_user(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
) -> User:
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise unauthorized("请先登录", "missing_token")
    return await get_user_by_token(session, credentials.credentials, container.settings)
