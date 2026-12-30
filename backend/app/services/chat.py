"""Conversations and messages."""

from __future__ import annotations

from sqlalchemy import func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.db import utcnow
from app.errors import bad_request, forbidden, not_found
from app.models import Conversation, Message, Profile, User
from app.schemas import ConversationOut, MessageList, MessageOut
from app.services import heuristic
from app.services.llm import LLMClient
from app.services.media import save_chat_image, validate_content_type
from app.services.moderation import assert_clean_text
from app.services.profile import public_profile
from app.services.safety import blocked_ids, is_blocked_between
from app.ws.manager import ConnectionManager

IMAGE_PREVIEW = "[图片]"


def message_preview(message: Message | None, fallback: str = "") -> str:
    if message is None:
        return fallback
    if (message.message_type or "text") == "image":
        return IMAGE_PREVIEW
    return message.content or fallback


def message_out(message: Message, viewer_id: int | None = None) -> MessageOut:
    out = MessageOut.model_validate(message)
    if not out.message_type:
        out.message_type = "text"
    if out.message_type == "image" and not out.content:
        out.content = IMAGE_PREVIEW
    out.sender_is_me = viewer_id is not None and message.sender_id == viewer_id
    return out


def message_event(message: MessageOut, kind: str = "new_message") -> dict:
    """WebSocket envelope with flat fields for the Android client plus the full message."""
    # V3 primary type is new_message; keep legacy "message"/"ack" for older clients.
    event_type = kind
    if kind == "message":
        event_type = "new_message"
    event = {
        "type": event_type,
        "conversation_id": message.conversation_id,
        "message_id": message.id,
        "content": message.content,
        "message_type": message.message_type,
        "image_url": message.image_url,
        "sender_id": message.sender_id,
        "created_at": message.created_at,
        "client_msg_id": message.client_msg_id,
        "message": message.model_dump(mode="json", exclude={"sender_is_me"}),
    }
    if kind == "ack":
        event["type"] = "ack"
        event["ack"] = True
    return event


async def unread_count_for(session: AsyncSession, conversation: Conversation, viewer_id: int) -> int:
    cursor = conversation.last_read_msg_id_of(viewer_id)
    return int(
        (
            await session.execute(
                select(func.count(Message.id)).where(
                    Message.conversation_id == conversation.id,
                    Message.sender_id != viewer_id,
                    Message.id > cursor,
                )
            )
        ).scalar_one()
    )


async def conversation_out(session: AsyncSession, conversation: Conversation, viewer_id: int) -> ConversationOut:
    peer_id = conversation.peer_of(viewer_id)
    peer = await session.get(Profile, peer_id)
    last = (
        await session.execute(
            select(Message).where(Message.conversation_id == conversation.id).order_by(Message.id.desc()).limit(1)
        )
    ).scalars().first()
    peer_profile = public_profile(peer)
    return ConversationOut(
        id=conversation.id,
        peer_id=peer_id,
        peer_nickname=peer.nickname,
        peer_age=peer.age,
        peer_city=peer.city,
        peer_avatar_url=peer_profile.avatar_url,
        peer=peer_profile,
        icebreaker=conversation.icebreaker,
        match_reason=conversation.match_reason,
        created_at=conversation.created_at,
        last_message_at=conversation.last_message_at,
        last_message_preview=message_preview(last, conversation.icebreaker),
        last_message=message_out(last, viewer_id) if last else None,
        unread_count=await unread_count_for(session, conversation, viewer_id),
    )


async def find_conversation(session: AsyncSession, a: int, b: int) -> Conversation | None:
    low, high = sorted((a, b))
    return (
        await session.execute(
            select(Conversation).where(Conversation.user_a_id == low, Conversation.user_b_id == high)
        )
    ).scalars().first()


async def get_or_create_conversation(
    session: AsyncSession, a: int, b: int, icebreaker: str, match_reason: str
) -> tuple[Conversation, bool]:
    existing = await find_conversation(session, a, b)
    if existing is not None:
        return existing, False
    low, high = sorted((a, b))
    now = utcnow()
    conversation = Conversation(
        user_a_id=low, user_b_id=high, icebreaker=icebreaker, match_reason=match_reason,
        created_at=now, last_message_at=now,
    )
    session.add(conversation)
    await session.flush()
    return conversation, True


async def list_conversations(session: AsyncSession, user_id: int) -> list[ConversationOut]:
    hidden = await blocked_ids(session, user_id)
    rows = (
        await session.execute(
            select(Conversation)
            .where(or_(Conversation.user_a_id == user_id, Conversation.user_b_id == user_id))
            .order_by(Conversation.last_message_at.desc(), Conversation.id.desc())
        )
    ).scalars().all()
    return [await conversation_out(session, c, user_id) for c in rows if c.peer_of(user_id) not in hidden]


async def get_member_conversation(session: AsyncSession, conversation_id: int, user_id: int) -> Conversation:
    conversation = await session.get(Conversation, conversation_id)
    if conversation is None or not conversation.has_member(user_id):
        raise not_found("会话不存在", "conversation_not_found")
    if await is_blocked_between(session, user_id, conversation.peer_of(user_id)):
        raise forbidden("该会话已不可用", "conversation_blocked")
    return conversation


async def list_messages(
    session: AsyncSession,
    conversation_id: int,
    user_id: int,
    *,
    limit: int = 50,
    before_id: int | None = None,
    after_id: int | None = None,
) -> MessageList:
    conversation = await get_member_conversation(session, conversation_id, user_id)
    query = select(Message).where(Message.conversation_id == conversation_id)
    if after_id is not None:
        rows = (
            await session.execute(query.where(Message.id > after_id).order_by(Message.id.asc()).limit(limit + 1))
        ).scalars().all()
        has_more = len(rows) > limit
        rows = rows[:limit]
    else:
        if before_id is not None:
            query = query.where(Message.id < before_id)
        rows = (await session.execute(query.order_by(Message.id.desc()).limit(limit + 1))).scalars().all()
        has_more = len(rows) > limit
        rows = list(reversed(rows[:limit]))
    return MessageList(
        conversation_id=conversation_id,
        icebreaker=conversation.icebreaker,
        items=[message_out(m, user_id) for m in rows],
        has_more=has_more,
    )


async def _store_message(
    session: AsyncSession,
    conversation: Conversation,
    sender_id: int,
    content: str,
    client_msg_id: str | None,
    *,
    message_type: str = "text",
    image_url: str = "",
) -> tuple[Message, bool]:
    if client_msg_id:
        existing = (
            await session.execute(
                select(Message).where(Message.sender_id == sender_id, Message.client_msg_id == client_msg_id)
            )
        ).scalars().first()
        if existing is not None:
            if existing.conversation_id != conversation.id:
                raise bad_request("消息标识重复", "duplicate_client_msg_id")
            return existing, False
    now = utcnow()
    message = Message(
        conversation_id=conversation.id,
        sender_id=sender_id,
        content=content,
        message_type=message_type or "text",
        image_url=image_url or "",
        client_msg_id=client_msg_id or None,
        created_at=now,
    )
    session.add(message)
    conversation.last_message_at = now
    try:
        await session.commit()
    except IntegrityError:
        await session.rollback()
        existing = (
            await session.execute(
                select(Message).where(Message.sender_id == sender_id, Message.client_msg_id == client_msg_id)
            )
        ).scalars().first()
        if existing is None:
            raise
        return existing, False
    return message, True


async def send_message(
    session: AsyncSession,
    conversation_id: int,
    sender_id: int,
    content: str,
    *,
    settings: Settings,
    manager: ConnectionManager,
    llm: LLMClient,
    client_msg_id: str | None = None,
    origin: str | None = None,
) -> tuple[MessageOut, MessageOut | None]:
    """Persist a text message, push it to both members and optionally add a demo reply.

    Returns (message, demo_reply). The caller is responsible for delivering the
    demo reply to `origin` when `origin` is excluded from the broadcast.
    """
    content = assert_clean_text(content, settings, field="消息", code="message_blocked")
    conversation = await get_member_conversation(session, conversation_id, sender_id)
    peer_id = conversation.peer_of(sender_id)
    if client_msg_id:
        message, created = await _store_message(session, conversation, sender_id, content, client_msg_id)
    else:
        channel = "ws" if origin else "rest"
        key = (sender_id, conversation_id, content)
        async with manager.send_lock(sender_id):
            echo_id = manager.take_echo(key, channel)
            echo = await session.get(Message, echo_id) if echo_id is not None else None
            if echo is not None:
                message, created = echo, False
            else:
                message, created = await _store_message(session, conversation, sender_id, content, None)
                manager.remember(key, channel, message.id)
    out = message_out(message, sender_id)
    if not created:
        return out, None

    await manager.push([sender_id, peer_id], message_event(out, "new_message"), origin)

    if not settings.demo_auto_reply:
        return out, None
    peer = await session.get(User, peer_id)
    if peer is None or not peer.is_demo:
        return out, None
    conversation = await session.get(Conversation, conversation_id)
    count = (
        await session.execute(
            select(func.count(Message.id)).where(
                Message.conversation_id == conversation_id, Message.sender_id == sender_id
            )
        )
    ).scalar_one()
    reply_text = None
    if llm.enabled:
        history = (
            await session.execute(
                select(Message).where(Message.conversation_id == conversation_id).order_by(Message.id.desc()).limit(10)
            )
        ).scalars().all()
        p = peer.profile
        reply_text = await llm.chat(
            f"你在扮演社交应用里的用户「{p.nickname}」，{p.age}岁，在{p.city}。简介：{p.bio}"
            f"兴趣：{'、'.join(p.interests)}。沟通风格：{p.communication_style}。用简体中文自然回复，不超过 60 字。",
            [
                {
                    "role": "assistant" if m.sender_id == peer_id else "user",
                    "content": m.content if (m.message_type or "text") == "text" else IMAGE_PREVIEW,
                }
                for m in reversed(history)
            ],
            max_tokens=160,
        )
    reply_text = (reply_text or heuristic.demo_reply(peer.profile, conversation.icebreaker, content, count))[:2000]
    reply, _ = await _store_message(session, conversation, peer_id, reply_text, None)
    reply_out = message_out(reply)
    await manager.push([sender_id], message_event(reply_out, "new_message"), origin)
    return out, reply_out


async def send_image_message(
    session: AsyncSession,
    conversation_id: int,
    sender_id: int,
    raw: bytes,
    *,
    settings: Settings,
    manager: ConnectionManager,
    content_type: str | None = None,
    client_msg_id: str | None = None,
) -> MessageOut:
    """Upload, persist and broadcast an image chat message."""
    validate_content_type(content_type)
    conversation = await get_member_conversation(session, conversation_id, sender_id)
    peer_id = conversation.peer_of(sender_id)
    image_url = save_chat_image(raw, settings, conversation_id=conversation_id, sender_id=sender_id)
    message, created = await _store_message(
        session,
        conversation,
        sender_id,
        IMAGE_PREVIEW,
        client_msg_id,
        message_type="image",
        image_url=image_url,
    )
    out = message_out(message, sender_id)
    if created:
        await manager.push([sender_id, peer_id], message_event(out, "new_message"))
    return out


async def mark_conversation_read(
    session: AsyncSession,
    conversation_id: int,
    user_id: int,
    message_id: int | None = None,
) -> tuple[Conversation, int]:
    conversation = await get_member_conversation(session, conversation_id, user_id)
    if message_id is None:
        latest = (
            await session.execute(
                select(func.max(Message.id)).where(Message.conversation_id == conversation_id)
            )
        ).scalar_one()
        message_id = int(latest or 0)
    else:
        exists = (
            await session.execute(
                select(Message.id).where(
                    Message.conversation_id == conversation_id, Message.id == message_id
                )
            )
        ).scalar_one_or_none()
        if exists is None:
            raise not_found("消息不存在", "message_not_found")
    conversation.set_last_read_msg_id(user_id, message_id)
    await session.commit()
    unread = await unread_count_for(session, conversation, user_id)
    return conversation, unread
