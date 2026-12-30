from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import DailyMatchesResponse, MatchActionRequest, MatchActionResponse
from app.services.matching import act_on_match, daily_matches
from app.services.ratelimit import limit_match

router = APIRouter(prefix="/matches", tags=["matches"])


@router.get("/daily", response_model=DailyMatchesResponse)
async def get_daily(
    limit: int | None = Query(default=None, ge=3, le=5),
    refresh: bool = Query(default=False, description="换一批推荐"),
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    await limit_match(container.cache, container.settings, user.id)
    return await daily_matches(
        session, user, container.settings, container.cache, container.llm, limit=limit, refresh=refresh
    )


@router.post("/{target_user_id}/action", response_model=MatchActionResponse)
async def match_action(
    target_user_id: int,
    data: MatchActionRequest,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    await limit_match(container.cache, container.settings, user.id)
    return await act_on_match(session, user, target_user_id, data.action, container.manager)
