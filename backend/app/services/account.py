"""Account soft-delete / cancellation (V4 store compliance)."""

from __future__ import annotations

import logging

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.db import utcnow
from app.errors import bad_request
from app.models import (
    Block,
    Conversation,
    MatchAction,
    Message,
    OnboardingSession,
    ProfilePhoto,
    Recommendation,
    Report,
    User,
)
from app.services.media import delete_upload_file
from app.ws.manager import ConnectionManager

logger = logging.getLogger(__name__)


async def delete_account(
    session: AsyncSession,
    user: User,
    settings: Settings,
    manager: ConnectionManager | None = None,
) -> dict:
    if user.is_deleted:
        raise bad_request("账号已注销", "already_deleted")
    if user.is_demo:
        raise bad_request("演示账号不可注销", "demo_delete_forbidden")

    user_id = user.id

    # Collect media URLs before wiping.
    avatar_url = (user.profile.avatar_url if user.profile else "") or ""
    photo_urls = [p.url for p in (user.photos or [])]
    image_messages = (
        await session.execute(
            select(Message.image_url).where(
                Message.sender_id == user_id,
                Message.message_type == "image",
                Message.image_url != "",
            )
        )
    ).scalars().all()

    # Soft-delete identity; scrub PII so phone/username can be re-registered.
    stamp = int(utcnow().timestamp())
    user.deleted_at = utcnow()
    user.username = f"deleted_{user_id}_{stamp}"
    user.phone = None
    user.password_hash = ""

    if user.profile is not None:
        profile = user.profile
        profile.nickname = "已注销用户"
        profile.bio = ""
        profile.city = ""
        profile.interests = []
        profile.tags = []
        profile.communication_style = ""
        profile.values = []
        profile.looking_for = ""
        profile.preference_summary = ""
        profile.avatar_url = ""
        profile.onboarding_completed = False
        profile.embedding = None

    # Remove album rows
    await session.execute(delete(ProfilePhoto).where(ProfilePhoto.user_id == user_id))
    await session.execute(delete(OnboardingSession).where(OnboardingSession.user_id == user_id))
    await session.execute(delete(Recommendation).where(Recommendation.user_id == user_id))
    await session.execute(delete(MatchAction).where((MatchAction.actor_id == user_id) | (MatchAction.target_id == user_id)))
    await session.execute(delete(Block).where((Block.blocker_id == user_id) | (Block.blocked_id == user_id)))
    await session.execute(delete(Report).where((Report.reporter_id == user_id) | (Report.target_id == user_id)))

    # Clear conversations the user participates in (messages cascade).
    conv_ids = (
        await session.execute(
            select(Conversation.id).where(
                (Conversation.user_a_id == user_id) | (Conversation.user_b_id == user_id)
            )
        )
    ).scalars().all()
    if conv_ids:
        await session.execute(delete(Message).where(Message.conversation_id.in_(conv_ids)))
        await session.execute(delete(Conversation).where(Conversation.id.in_(conv_ids)))

    await session.commit()

    for url in [avatar_url, *photo_urls, *image_messages]:
        delete_upload_file(url, settings)
    avatar_file = settings.avatar_dir / f"{user_id}.webp"
    if avatar_file.is_file():
        try:
            avatar_file.unlink()
        except OSError:
            logger.warning("Failed to remove avatar file %s", avatar_file)

    if manager is not None:
        await manager.push([user_id], {"type": "account_deleted", "user_id": str(user_id)})

    logger.info("Account soft-deleted user_id=%s", user_id)
    return {"deleted": True, "message": "账号已注销，相关数据已清理"}
