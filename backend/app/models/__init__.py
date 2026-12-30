"""ORM models."""

from __future__ import annotations

from datetime import datetime

from sqlalchemy import (
    JSON,
    Boolean,
    CheckConstraint,
    Float,
    ForeignKey,
    Index,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import VECTOR_DIM, Base, EmbeddingVector, UTCDateTime, utcnow


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    username: Mapped[str | None] = mapped_column(String(32), unique=True, nullable=True)
    phone: Mapped[str | None] = mapped_column(String(20), unique=True, nullable=True)
    password_hash: Mapped[str] = mapped_column(String(128), default="")
    is_demo: Mapped[bool] = mapped_column(Boolean, default=False)
    demo_auto_like: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)
    # Soft-delete marker (V4 account cancellation). Null means active.
    deleted_at: Mapped[datetime | None] = mapped_column(UTCDateTime, nullable=True, default=None)

    profile: Mapped["Profile"] = relationship(
        back_populates="user", uselist=False, lazy="selectin", cascade="all, delete-orphan"
    )
    photos: Mapped[list["ProfilePhoto"]] = relationship(
        back_populates="user",
        lazy="selectin",
        cascade="all, delete-orphan",
        order_by="ProfilePhoto.sort_order",
    )

    @property
    def is_deleted(self) -> bool:
        return self.deleted_at is not None


class Profile(Base):
    __tablename__ = "profiles"

    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    nickname: Mapped[str] = mapped_column(String(32), default="")
    city: Mapped[str] = mapped_column(String(32), default="", index=True)
    age: Mapped[int] = mapped_column(Integer, default=25)
    gender: Mapped[str] = mapped_column(String(16), default="other")
    bio: Mapped[str] = mapped_column(Text, default="")
    interests: Mapped[list] = mapped_column(JSON, default=list)
    tags: Mapped[list] = mapped_column(JSON, default=list)
    communication_style: Mapped[str] = mapped_column(String(200), default="")
    values: Mapped[list] = mapped_column("core_values", JSON, default=list)
    looking_for: Mapped[str] = mapped_column(String(200), default="")
    preference_summary: Mapped[str] = mapped_column(Text, default="")
    avatar_url: Mapped[str] = mapped_column(String(500), default="")

    filter_city: Mapped[str] = mapped_column(String(32), default="")
    same_city_preferred: Mapped[bool] = mapped_column(Boolean, default=True)
    age_min: Mapped[int] = mapped_column(Integer, default=18)
    age_max: Mapped[int] = mapped_column(Integer, default=45)
    gender_preference: Mapped[str] = mapped_column(String(16), default="any")

    onboarding_completed: Mapped[bool] = mapped_column(Boolean, default=False)
    embedding: Mapped[list | None] = mapped_column(EmbeddingVector(VECTOR_DIM), nullable=True)
    updated_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow, onupdate=utcnow)

    user: Mapped[User] = relationship(back_populates="profile")
    # View-only gallery for serialization (owned by User.photos).
    photos: Mapped[list["ProfilePhoto"]] = relationship(
        "ProfilePhoto",
        primaryjoin="Profile.user_id == foreign(ProfilePhoto.user_id)",
        viewonly=True,
        lazy="selectin",
        order_by="ProfilePhoto.sort_order",
    )


class ProfilePhoto(Base):
    """User life album photo (max 4 per user, separate from avatar)."""

    __tablename__ = "profile_photos"
    __table_args__ = (Index("ix_profile_photos_user", "user_id"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    url: Mapped[str] = mapped_column(String(500))
    sort_order: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)

    user: Mapped[User] = relationship(back_populates="photos")


class OnboardingSession(Base):
    __tablename__ = "onboarding_sessions"

    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    turns: Mapped[list] = mapped_column(JSON, default=list)
    completed: Mapped[bool] = mapped_column(Boolean, default=False)
    updated_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow, onupdate=utcnow)


class MatchAction(Base):
    __tablename__ = "match_actions"
    __table_args__ = (
        UniqueConstraint("actor_id", "target_id", name="uq_match_action_pair"),
        CheckConstraint("action IN ('like', 'skip')", name="ck_match_action"),
        Index("ix_match_actions_target", "target_id", "action"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    actor_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    target_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    action: Mapped[str] = mapped_column(String(8))
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)


class Recommendation(Base):
    """Persisted daily recommendation so reasons/icebreakers stay stable."""

    __tablename__ = "recommendations"
    __table_args__ = (
        UniqueConstraint("user_id", "day", "target_id", name="uq_recommendation"),
        Index("ix_recommendations_user_day", "user_id", "day"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    target_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    day: Mapped[str] = mapped_column(String(10))
    batch: Mapped[int] = mapped_column(Integer, default=0)
    rank: Mapped[int] = mapped_column(Integer, default=0)
    fingerprint: Mapped[str] = mapped_column(String(64), default="")
    match_score: Mapped[float] = mapped_column(Float, default=0.0)
    similarity: Mapped[float] = mapped_column(Float, default=0.0)
    match_reason: Mapped[str] = mapped_column(Text, default="")
    icebreaker: Mapped[str] = mapped_column(Text, default="")
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)


class Conversation(Base):
    __tablename__ = "conversations"
    __table_args__ = (
        UniqueConstraint("user_a_id", "user_b_id", name="uq_conversation_pair"),
        CheckConstraint("user_a_id < user_b_id", name="ck_conversation_order"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_a_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    user_b_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    icebreaker: Mapped[str] = mapped_column(Text, default="")
    match_reason: Mapped[str] = mapped_column(Text, default="")
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)
    last_message_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)
    # Per-participant read cursor (last read message id). 0 means nothing read yet.
    user_a_last_read_msg_id: Mapped[int] = mapped_column(Integer, default=0)
    user_b_last_read_msg_id: Mapped[int] = mapped_column(Integer, default=0)

    def peer_of(self, user_id: int) -> int:
        return self.user_b_id if user_id == self.user_a_id else self.user_a_id

    def has_member(self, user_id: int) -> bool:
        return user_id in (self.user_a_id, self.user_b_id)

    def last_read_msg_id_of(self, user_id: int) -> int:
        if user_id == self.user_a_id:
            return self.user_a_last_read_msg_id
        if user_id == self.user_b_id:
            return self.user_b_last_read_msg_id
        raise ValueError("user is not a conversation member")

    def set_last_read_msg_id(self, user_id: int, message_id: int) -> None:
        if user_id == self.user_a_id:
            self.user_a_last_read_msg_id = max(self.user_a_last_read_msg_id, message_id)
        elif user_id == self.user_b_id:
            self.user_b_last_read_msg_id = max(self.user_b_last_read_msg_id, message_id)
        else:
            raise ValueError("user is not a conversation member")


class Message(Base):
    __tablename__ = "messages"
    __table_args__ = (
        Index("ix_messages_conversation", "conversation_id", "id"),
        UniqueConstraint("sender_id", "client_msg_id", name="uq_message_client_id"),
        CheckConstraint("message_type IN ('text', 'image')", name="ck_message_type"),
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    conversation_id: Mapped[int] = mapped_column(ForeignKey("conversations.id", ondelete="CASCADE"))
    sender_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    content: Mapped[str] = mapped_column(Text, default="")
    # V4: text (default, backward compatible) or image
    message_type: Mapped[str] = mapped_column(String(16), default="text")
    image_url: Mapped[str] = mapped_column(String(500), default="")
    client_msg_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)


class Block(Base):
    __tablename__ = "blocks"
    __table_args__ = (UniqueConstraint("blocker_id", "blocked_id", name="uq_block_pair"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    blocker_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    blocked_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    reason: Mapped[str] = mapped_column(String(200), default="")
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)


class Report(Base):
    __tablename__ = "reports"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    reporter_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    target_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    conversation_id: Mapped[int | None] = mapped_column(
        ForeignKey("conversations.id", ondelete="SET NULL"), nullable=True
    )
    reason: Mapped[str] = mapped_column(String(100))
    detail: Mapped[str] = mapped_column(Text, default="")
    status: Mapped[str] = mapped_column(String(16), default="pending")
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=utcnow)


__all__ = [
    "Block",
    "Conversation",
    "MatchAction",
    "Message",
    "OnboardingSession",
    "Profile",
    "ProfilePhoto",
    "Recommendation",
    "Report",
    "User",
]
