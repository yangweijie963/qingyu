"""Life-album photo management (max N per user)."""

from __future__ import annotations

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.errors import bad_request, not_found
from app.models import ProfilePhoto, User
from app.schemas import PhotoOut, ProfileOut
from app.services.media import delete_upload_file, save_profile_photo, validate_content_type
from app.services.profile import profile_out


def photo_out(photo: ProfilePhoto) -> PhotoOut:
    return PhotoOut(id=photo.id, url=photo.url, sort_order=photo.sort_order, created_at=photo.created_at)


def photos_for_user(user: User) -> list[PhotoOut]:
    return [photo_out(p) for p in sorted(user.photos or [], key=lambda p: (p.sort_order, p.id))]


async def add_photo(
    session: AsyncSession,
    user: User,
    raw: bytes,
    settings: Settings,
    *,
    content_type: str | None = None,
) -> ProfileOut:
    validate_content_type(content_type)
    count = int(
        (
            await session.execute(select(func.count(ProfilePhoto.id)).where(ProfilePhoto.user_id == user.id))
        ).scalar_one()
    )
    if count >= settings.photo_max_count:
        raise bad_request(f"生活相册最多 {settings.photo_max_count} 张", "photo_limit")

    url = save_profile_photo(raw, settings, user_id=user.id)
    photo = ProfilePhoto(user_id=user.id, url=url, sort_order=count)
    session.add(photo)
    await session.commit()
    await session.refresh(user)
    return profile_out(user.profile)


async def delete_photo(
    session: AsyncSession,
    user: User,
    photo_id: int,
    settings: Settings,
) -> ProfileOut:
    photo = await session.get(ProfilePhoto, photo_id)
    if photo is None or photo.user_id != user.id:
        raise not_found("照片不存在", "photo_not_found")
    url = photo.url
    await session.delete(photo)
    await session.flush()

    # Compact sort_order
    remaining = (
        await session.execute(
            select(ProfilePhoto).where(ProfilePhoto.user_id == user.id).order_by(ProfilePhoto.sort_order, ProfilePhoto.id)
        )
    ).scalars().all()
    for index, item in enumerate(remaining):
        item.sort_order = index
    await session.commit()
    delete_upload_file(url, settings)
    await session.refresh(user)
    return profile_out(user.profile)
