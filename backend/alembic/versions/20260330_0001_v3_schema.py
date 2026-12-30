"""Initial V3 schema (users, profiles with avatar_url, conversations with read cursors).

Revision ID: 20260330_0001
Revises:
Create Date: 2026-03-30

"""

from __future__ import annotations

from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op

revision: str = "20260330_0001"
down_revision: Union[str, None] = None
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
    # Fresh install: create the full schema from SQLAlchemy metadata.
    # Existing V2 DBs already have tables via create_all — only add V3 columns.
    if not _has_table("users"):
        from app.db import Base
        import app.models  # noqa: F401

        bind = op.get_bind()
        if bind.dialect.name == "postgresql":
            op.execute(sa.text("CREATE EXTENSION IF NOT EXISTS vector"))
        Base.metadata.create_all(bind=bind)
        return

    if _has_table("conversations"):
        if not _has_column("conversations", "user_a_last_read_msg_id"):
            op.add_column(
                "conversations",
                sa.Column("user_a_last_read_msg_id", sa.Integer(), server_default="0", nullable=False),
            )
        if not _has_column("conversations", "user_b_last_read_msg_id"):
            op.add_column(
                "conversations",
                sa.Column("user_b_last_read_msg_id", sa.Integer(), server_default="0", nullable=False),
            )

    if _has_table("profiles") and not _has_column("profiles", "avatar_url"):
        op.add_column(
            "profiles",
            sa.Column("avatar_url", sa.String(length=500), server_default="", nullable=False),
        )


def downgrade() -> None:
    if _has_table("conversations"):
        if _has_column("conversations", "user_b_last_read_msg_id"):
            op.drop_column("conversations", "user_b_last_read_msg_id")
        if _has_column("conversations", "user_a_last_read_msg_id"):
            op.drop_column("conversations", "user_a_last_read_msg_id")
