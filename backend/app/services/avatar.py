"""Avatar upload, validation, and storage."""

from __future__ import annotations

import io
import logging
from pathlib import Path

from PIL import Image, UnidentifiedImageError

from app.config import Settings
from app.errors import bad_request
from app.models import Profile

logger = logging.getLogger(__name__)

ALLOWED_CONTENT_TYPES = {
    "image/jpeg": "JPEG",
    "image/jpg": "JPEG",
    "image/png": "PNG",
    "image/webp": "WEBP",
}
ALLOWED_FORMATS = {"JPEG", "PNG", "WEBP"}


def ensure_avatar_dir(settings: Settings) -> Path:
    path = settings.avatar_dir
    path.mkdir(parents=True, exist_ok=True)
    return path


def avatar_public_path(user_id: int) -> str:
    return f"/uploads/avatars/{user_id}.webp"


def process_avatar_bytes(raw: bytes, *, max_bytes: int, size: int) -> bytes:
    if not raw:
        raise bad_request("请选择要上传的图片", "avatar_empty")
    if len(raw) > max_bytes:
        raise bad_request(f"头像不能超过 {max_bytes // (1024 * 1024)}MB", "avatar_too_large")
    try:
        image = Image.open(io.BytesIO(raw))
        image.load()
    except UnidentifiedImageError as exc:
        raise bad_request("无法识别的图片格式，请上传 JPEG / PNG / WebP", "avatar_invalid") from exc
    except OSError as exc:
        raise bad_request("图片已损坏，请重新选择", "avatar_corrupt") from exc

    fmt = (image.format or "").upper()
    if fmt not in ALLOWED_FORMATS:
        raise bad_request("仅支持 JPEG / PNG / WebP 格式", "avatar_format")

    image = image.convert("RGBA") if image.mode in ("P", "RGBA", "LA") else image.convert("RGB")
    width, height = image.size
    side = min(width, height)
    left = (width - side) // 2
    top = (height - side) // 2
    image = image.crop((left, top, left + side, top + side))
    image = image.resize((size, size), Image.Resampling.LANCZOS)
    if image.mode != "RGB":
        background = Image.new("RGB", image.size, (255, 255, 255))
        background.paste(image, mask=image.split()[-1] if image.mode == "RGBA" else None)
        image = background

    out = io.BytesIO()
    image.save(out, format="WEBP", quality=85, method=4)
    return out.getvalue()


async def save_avatar(profile: Profile, raw: bytes, settings: Settings) -> str:
    payload = process_avatar_bytes(raw, max_bytes=settings.avatar_max_bytes, size=settings.avatar_size)
    directory = ensure_avatar_dir(settings)
    target = directory / f"{profile.user_id}.webp"
    target.write_bytes(payload)
    url = avatar_public_path(profile.user_id)
    profile.avatar_url = url
    logger.info("Saved avatar for user %s -> %s", profile.user_id, target)
    return url
