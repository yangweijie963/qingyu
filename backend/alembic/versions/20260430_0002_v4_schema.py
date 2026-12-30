"""V4 schema: message image fields, profile photos, user soft-delete.

Revision ID: 20260430_0002
Revises: 20260330_0001
Create Date: 2026-04-30

"""

from __future__ import annotations

from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op

revision: str = "20260430_0002"
down_revision: Union[str, None] = "20260330_0001"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def _has_table(name: str) -> bool:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    return name in inspector.get_table_names()


def _has_column(table: str, column: str) -> bool:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if table not in inspector.get_table_names():
        return False
    return any(col["name"] == column for col in inspector.get_columns(table))


def upgrade() -> None:
    if not _has_table("users"):
        from app.db import Base
        import app.models  # noqa: F401

        bind = op.get_bind()
        if bind.dialect.name == "postgresql":
            op.execute(sa.text("CREATE EXTENSION IF NOT EXISTS vector"))
        Base.metadata.create_all(bind=bind)
        return

    if _has_table("users") and not _has_column("users", "deleted_at"):
        op.add_column("users", sa.Column("deleted_at", sa.DateTime(timezone=True), nullable=True))

    if _has_table("messages"):
        if not _has_column("messages", "message_type"):
            op.add_column(
                "messages",
                sa.Column("message_type", sa.String(length=16), server_default="text", nullable=False),
            )
        if not _has_column("messages", "image_url"):
            op.add_column(
                "messages",
                sa.Column("image_url", sa.String(length=500), server_default="", nullable=False),
            )

    if not _has_table("profile_photos"):
        op.create_table(
            "profile_photos",
            sa.Column("id", sa.Integer(), primary_key=True),
            sa.Column("user_id", sa.Integer(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
            sa.Column("url", sa.String(length=500), nullable=False),
            sa.Column("sort_order", sa.Integer(), server_default="0", nullable=False),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        )
        op.create_index("ix_profile_photos_user", "profile_photos", ["user_id"])


def downgrade() -> None:
    if _has_table("profile_photos"):
        op.drop_index("ix_profile_photos_user", table_name="profile_photos")
        op.drop_table("profile_photos")
    if _has_table("messages"):
        if _has_column("messages", "image_url"):
            op.drop_column("messages", "image_url")
        if _has_column("messages", "message_type"):
            op.drop_column("messages", "message_type")
    if _has_table("users") and _has_column("users", "deleted_at"):
        op.drop_column("users", "deleted_at")
