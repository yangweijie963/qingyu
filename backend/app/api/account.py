from fastapi import APIRouter, Depends

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import AccountDeleteResponse
from app.services.account import delete_account
from sqlalchemy.ext.asyncio import AsyncSession

router = APIRouter(tags=["account"])


@router.delete("/account", response_model=AccountDeleteResponse)
async def cancel_account(
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    result = await delete_account(session, user, container.settings, container.manager)
    return AccountDeleteResponse(**result)
