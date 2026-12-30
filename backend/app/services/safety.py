"""Blocking and reporting."""

from __future__ import annotations

from sqlalchemy import or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.errors import bad_request, not_found
from app.models import Block, Conversation, Report, User


async def blocked_ids(session: AsyncSession, user_id: int) -> set[int]:
    """Users hidden from `user_id`: people they blocked and people who blocked them."""
    rows = await session.execute(
        select(Block.blocker_id, Block.blocked_id).where(
            or_(Block.blocker_id == user_id, Block.blocked_id == user_id)
        )
    )
    return {b if a == user_id else a for a, b in rows}


async def is_blocked_between(session: AsyncSession, a: int, b: int) -> bool:
    row = await session.execute(
        select(Block.id)
        .where(
            or_(
                (Block.blocker_id == a) & (Block.blocked_id == b),
                (Block.blocker_id == b) & (Block.blocked_id == a),
            )
        )
        .limit(1)
    )
    return row.first() is not None


async def require_target(session: AsyncSession, user_id: int, target_id: int) -> User:
    if target_id == user_id:
        raise bad_request("不能对自己执行该操作", "self_target")
    target = await session.get(User, target_id)
    if target is None:
        raise not_found("用户不存在", "user_not_found")
    return target


async def _ensure_block(session: AsyncSession, user_id: int, target_id: int, reason: str) -> None:
    existing = await session.execute(
        select(Block.id).where(Block.blocker_id == user_id, Block.blocked_id == target_id)
    )
    if existing.first() is None:
        session.add(Block(blocker_id=user_id, blocked_id=target_id, reason=reason[:200]))


async def block_user(session: AsyncSession, user_id: int, target_id: int, reason: str = "") -> None:
    await require_target(session, user_id, target_id)
    await _ensure_block(session, user_id, target_id, reason)
    try:
        await session.commit()
    except IntegrityError:
        await session.rollback()


async def report_user(
    session: AsyncSession,
    user_id: int,
    target_id: int,
    reason: str,
    detail: str = "",
    conversation_id: int | None = None,
    block: bool = True,
) -> Report:
    await require_target(session, user_id, target_id)
    if conversation_id is not None:
        conversation = await session.get(Conversation, conversation_id)
        if conversation is None or not (conversation.has_member(user_id) and conversation.has_member(target_id)):
            raise not_found("会话不存在", "conversation_not_found")
    report = Report(
        reporter_id=user_id,
        target_id=target_id,
        conversation_id=conversation_id,
        reason=reason.strip() or "其他",
        detail=detail.strip(),
        status="pending",
    )
    session.add(report)
    if block:
        await _ensure_block(session, user_id, target_id, f"举报：{reason}")
    await session.commit()
    return report
