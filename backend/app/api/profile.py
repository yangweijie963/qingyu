from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import OnboardingRequest, OnboardingResponse, ProfileOut, ProfileUpdate
from app.services.matching import invalidate_matches
from app.services.onboarding import onboarding_chat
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
    profile = apply_profile_update(user.profile, data)
    await session.commit()
    await invalidate_matches(container.cache, container.settings, user.id)
    return profile_out(profile)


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
