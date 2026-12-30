from fastapi import APIRouter, Depends, File, UploadFile, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.errors import bad_request
from app.models import User
from app.schemas import OnboardingRequest, OnboardingResponse, ProfileOut, ProfileUpdate
from app.services.avatar import ALLOWED_CONTENT_TYPES, save_avatar
from app.services.matching import invalidate_matches
from app.services.onboarding import onboarding_chat
from app.services.photos import add_photo, delete_photo
from app.services.profile import apply_profile_update, profile_out

router = APIRouter(tags=["profile"])


@router.get("/profile", response_model=ProfileOut)
async def get_profile(user: User = Depends(get_current_user)):
    return profile_out(user.profile)


@router.put("/profile", response_model=ProfileOut)
async def update_profile(
    data: ProfileUpdate,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    profile = apply_profile_update(user.profile, data, container.settings)
    await session.commit()
    await invalidate_matches(container.cache, container.settings, user.id)
    return profile_out(profile)


@router.post("/profile/avatar", response_model=ProfileOut, status_code=status.HTTP_200_OK)
async def upload_avatar(
    file: UploadFile = File(..., description="JPEG / PNG / WebP 头像"),
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    content_type = (file.content_type or "").split(";")[0].strip().lower()
    if content_type and content_type not in ALLOWED_CONTENT_TYPES:
        raise bad_request("仅支持 JPEG / PNG / WebP 格式", "avatar_format")
    raw = await file.read()
    await save_avatar(user.profile, raw, container.settings)
    await session.commit()
    return profile_out(user.profile)


@router.post("/profile/photos", response_model=ProfileOut, status_code=status.HTTP_201_CREATED)
async def upload_photo(
    file: UploadFile = File(..., description="JPEG / PNG / WebP 生活照"),
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    raw = await file.read()
    return await add_photo(
        session,
        user,
        raw,
        container.settings,
        content_type=file.content_type,
    )


@router.delete("/profile/photos/{photo_id}", response_model=ProfileOut)
async def remove_photo(
    photo_id: int,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    return await delete_photo(session, user, photo_id, container.settings)


@router.post("/onboarding/chat", response_model=OnboardingResponse, tags=["onboarding"])
async def onboarding(
    data: OnboardingRequest | None = None,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    result = await onboarding_chat(session, user, data or OnboardingRequest(), container.settings, container.llm)
    if result.completed:
        await invalidate_matches(container.cache, container.settings, user.id)
    return result
