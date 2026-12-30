"""Shared image processing for chat images and life-album photos (V4)."""

from __future__ import annotations

import io
import logging
import uuid
from pathlib import Path

from PIL import Image, UnidentifiedImageError

from app.config import Settings
from app.errors import bad_request

logger = logging.getLogger(__name__)

ALLOWED_CONTENT_TYPES = {
    "image/jpeg": "JPEG",
    "image/jpg": "JPEG",
    "image/png": "PNG",
    "image/webp": "WEBP",
}
ALLOWED_FORMATS = {"JPEG", "PNG", "WEBP"}


def ensure_dir(path: Path) -> Path:
    path.mkdir(parents=True, exist_ok=True)
    return path


def ensure_media_dirs(settings: Settings) -> None:
    ensure_dir(settings.avatar_dir)
    ensure_dir(settings.chat_image_dir)
    ensure_dir(settings.photo_dir)


def validate_content_type(content_type: str | None) -> None:
    if not content_type:
        return
    ctype = content_type.split(";")[0].strip().lower()
    if ctype and ctype not in ALLOWED_CONTENT_TYPES:
        raise bad_request("仅支持 JPEG / PNG / WebP 格式", "image_format")


def process_image_bytes(
    raw: bytes,
    *,
    max_bytes: int,
    max_edge: int,
    label: str = "图片",
) -> bytes:
    if not raw:
        raise bad_request(f"请选择要上传的{label}", "image_empty")
    if len(raw) > max_bytes:
        raise bad_request(f"{label}不能超过 {max_bytes // (1024 * 1024)}MB", "image_too_large")
    try:
        image = Image.open(io.BytesIO(raw))
        image.load()
    except UnidentifiedImageError as exc:
        raise bad_request("无法识别的图片格式，请上传 JPEG / PNG / WebP", "image_invalid") from exc
    except OSError as exc:
        raise bad_request("图片已损坏，请重新选择", "image_corrupt") from exc

    fmt = (image.format or "").upper()
    if fmt not in ALLOWED_FORMATS:
        raise bad_request("仅支持 JPEG / PNG / WebP 格式", "image_format")

    image = image.convert("RGBA") if image.mode in ("P", "RGBA", "LA") else image.convert("RGB")
    width, height = image.size
    longest = max(width, height)
    if longest > max_edge:
        scale = max_edge / float(longest)
        image = image.resize(
            (max(1, int(width * scale)), max(1, int(height * scale))),
            Image.Resampling.LANCZOS,
        )

    if image.mode != "RGB":
        background = Image.new("RGB", image.size, (255, 255, 255))
        background.paste(image, mask=image.split()[-1] if image.mode == "RGBA" else None)
        image = background

    out = io.BytesIO()
    image.save(out, format="WEBP", quality=82, method=4)
    return out.getvalue()


def save_chat_image(raw: bytes, settings: Settings, *, conversation_id: int, sender_id: int) -> str:
    payload = process_image_bytes(
        raw,
        max_bytes=settings.chat_image_max_bytes,
        max_edge=settings.chat_image_max_edge,
        label="聊天图片",
    )
    directory = ensure_dir(settings.chat_image_dir)
    name = f"{conversation_id}_{sender_id}_{uuid.uuid4().hex}.webp"
    target = directory / name
    target.write_bytes(payload)
    url = f"/uploads/{settings.chat_image_subdir}/{name}"
    logger.info("Saved chat image %s", target)
    return url


def save_profile_photo(raw: bytes, settings: Settings, *, user_id: int) -> str:
    payload = process_image_bytes(
        raw,
        max_bytes=settings.photo_max_bytes,
        max_edge=settings.photo_max_edge,
        label="生活照",
    )
    directory = ensure_dir(settings.photo_dir)
    name = f"{user_id}_{uuid.uuid4().hex}.webp"
    target = directory / name
    target.write_bytes(payload)
    url = f"/uploads/{settings.photo_subdir}/{name}"
    logger.info("Saved profile photo %s", target)
    return url


def delete_upload_file(url: str, settings: Settings) -> None:
    """Best-effort delete of a previously saved /uploads/... file."""
    if not url or not url.startswith("/uploads/"):
        return
    relative = url[len("/uploads/") :]
    target = settings.upload_root / relative
    try:
        if target.is_file():
            target.unlink()
    except OSError:
        logger.warning("Failed to delete upload %s", target)
