"""Application settings loaded from environment variables / `.env`."""

from __future__ import annotations

import logging
import os
import secrets
from functools import lru_cache
from pathlib import Path

from pydantic import Field, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

logger = logging.getLogger(__name__)

LOCAL_ENVS = {"local", "dev", "development", "test"}
DEFAULT_SQLITE_URL = "sqlite+aiosqlite:///./data/qingyu.db"


def normalize_database_url(url: str) -> str:
    """Accept plain sqlite/postgres URLs and map them to async drivers."""
    if url.startswith("sqlite://"):
        return "sqlite+aiosqlite://" + url[len("sqlite://") :]
    if url.startswith("postgres://"):
        return "postgresql+asyncpg://" + url[len("postgres://") :]
    if url.startswith("postgresql://"):
        return "postgresql+asyncpg://" + url[len("postgresql://") :]
    return url


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        case_sensitive=False,
    )

    app_env: str = "local"
    app_name: str = "轻遇 Qingyu API"
    api_prefix: str = "/api/v1"

    database_url: str = DEFAULT_SQLITE_URL
    database_echo: bool = False
    redis_url: str = ""

    jwt_secret: str = ""
    jwt_secret_file: str = ""
    jwt_algorithm: str = "HS256"
    jwt_expire_minutes: int = 60 * 24 * 7
    bcrypt_rounds: int = Field(default=12, ge=4, le=16)

    cors_origins: str = "*"

    llm_base_url: str = "https://api.openai.com/v1"
    llm_api_key: str = ""
    llm_model: str = "gpt-4o-mini"
    llm_timeout_seconds: float = 20.0

    onboarding_turns: int = Field(default=4, ge=3, le=5)
    daily_match_limit: int = Field(default=5, ge=3, le=5)
    match_cache_ttl_seconds: int = 60 * 60 * 24
    timezone_offset_hours: int = 8

    seed_demo_users: bool = True
    demo_auto_like: bool = True
    demo_auto_reply: bool = True

    # Avatar uploads (V3)
    upload_dir: str = "uploads"
    avatar_subdir: str = "avatars"
    avatar_max_bytes: int = 5 * 1024 * 1024
    avatar_size: int = 512
    public_base_url: str = ""

    # Chat images & life album (V4)
    chat_image_subdir: str = "chat"
    photo_subdir: str = "photos"
    chat_image_max_bytes: int = 8 * 1024 * 1024
    photo_max_bytes: int = 8 * 1024 * 1024
    chat_image_max_edge: int = 1600
    photo_max_edge: int = 1600
    photo_max_count: int = 4

    # SMS verification (V4) — console | aliyun | tencent
    sms_provider: str = "console"
    sms_code_ttl_seconds: int = 300
    sms_resend_interval_seconds: int = 60
    sms_code_length: int = 6
    # Optional provider credentials (unused by console)
    sms_access_key: str = ""
    sms_access_secret: str = ""
    sms_sign_name: str = "轻遇"
    sms_template_code: str = ""

    # Content safety (V4)
    sensitive_words: str = ""
    sensitive_words_file: str = ""

    # Rate limiting (V4). Set rate_limit_enabled=false in tests if needed.
    rate_limit_enabled: bool = True
    rate_limit_auth_per_minute: int = 30
    rate_limit_sms_per_minute: int = 5
    rate_limit_match_per_minute: int = 60

    @field_validator("app_env")
    @classmethod
    def _lower_env(cls, value: str) -> str:
        return (value or "local").strip().lower()

    @field_validator("database_url")
    @classmethod
    def _normalize_db(cls, value: str) -> str:
        return normalize_database_url(value.strip() or DEFAULT_SQLITE_URL)

    @model_validator(mode="after")
    def _ensure_secret(self) -> "Settings":
        if not self.jwt_secret:
            self.jwt_secret = self._generated_secret()
        return self

    @property
    def is_sqlite(self) -> bool:
        return self.database_url.startswith("sqlite")

    @property
    def is_postgres(self) -> bool:
        return self.database_url.startswith("postgresql")

    @property
    def is_local(self) -> bool:
        return self.app_env in LOCAL_ENVS or self.is_sqlite

    @property
    def use_redis(self) -> bool:
        return bool(self.redis_url) and not self.is_local

    @property
    def llm_enabled(self) -> bool:
        return bool(self.llm_api_key and self.llm_base_url and self.llm_model)

    @property
    def cors_origin_list(self) -> list[str]:
        origins = [o.strip() for o in self.cors_origins.split(",") if o.strip()]
        return origins or ["*"]

    def sqlite_path(self) -> Path | None:
        if not self.is_sqlite:
            return None
        raw = self.database_url.split(":///", 1)[-1].split("?", 1)[0]
        if not raw or raw == ":memory:":
            return None
        return Path(raw)

    @property
    def upload_root(self) -> Path:
        path = Path(self.upload_dir)
        if not path.is_absolute():
            db_path = self.sqlite_path()
            base = db_path.parent if db_path is not None else Path(".")
            path = (base / path).resolve()
        return path

    @property
    def avatar_dir(self) -> Path:
        return self.upload_root / self.avatar_subdir

    @property
    def chat_image_dir(self) -> Path:
        return self.upload_root / self.chat_image_subdir

    @property
    def photo_dir(self) -> Path:
        return self.upload_root / self.photo_subdir

    @property
    def sms_provider_name(self) -> str:
        return (self.sms_provider or "console").strip().lower()

    def _generated_secret(self) -> str:
        if self.app_env in {"prod", "production"} and not self.is_sqlite:
            raise ValueError("生产环境必须设置 JWT_SECRET")
        target: Path | None = None
        if self.jwt_secret_file:
            target = Path(self.jwt_secret_file)
        else:
            db_path = self.sqlite_path()
            if db_path is not None:
                target = db_path.parent / ".jwt_secret"
        if target is None:
            logger.warning("JWT_SECRET 未设置，已生成临时密钥；重启后已签发的令牌将失效")
            return secrets.token_urlsafe(48)
        try:
            if target.exists():
                existing = target.read_text(encoding="utf-8").strip()
                if existing:
                    return existing
            target.parent.mkdir(parents=True, exist_ok=True)
            secret = secrets.token_urlsafe(48)
            fd = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
            with os.fdopen(fd, "w", encoding="utf-8") as fh:
                fh.write(secret)
            logger.warning("JWT_SECRET 未设置，已生成并保存到 %s", target)
            return secret
        except OSError:
            logger.warning("无法写入 JWT 密钥文件 %s，改用临时密钥", target)
            return secrets.token_urlsafe(48)


@lru_cache
def get_settings() -> Settings:
    return Settings()
