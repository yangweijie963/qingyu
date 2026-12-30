from fastapi import APIRouter, Depends, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import BlockRequest, BlockResponse, ReportRequest, ReportResponse
from app.services.safety import block_user, report_user

router = APIRouter(prefix="/safety", tags=["safety"])


async def _notify_block(container: Container, a: int, b: int) -> None:
    await container.manager.push([a], {"type": "blocked", "user_id": str(b)})
    await container.manager.push([b], {"type": "blocked", "user_id": str(a)})


@router.post("/block", response_model=BlockResponse)
async def block(
    data: BlockRequest,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    user_id = user.id
    await block_user(session, user_id, data.target_user_id, data.reason)
    await _notify_block(container, user_id, data.target_user_id)
    return BlockResponse(target_user_id=data.target_user_id, message="已拉黑，对方不会再出现在推荐和会话中")


@router.post("/report", response_model=ReportResponse, status_code=status.HTTP_201_CREATED)
async def report(
    data: ReportRequest,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    user_id = user.id
    record = await report_user(
        session, user_id, data.target_user_id, data.reason, data.detail, data.conversation_id, data.block
    )
    if data.block:
        await _notify_block(container, user_id, data.target_user_id)
    return ReportResponse(
        id=record.id,
        target_user_id=record.target_id,
        reason=record.reason,
        status=record.status,
        blocked=data.block,
        message="举报已提交，感谢你的反馈",
        created_at=record.created_at,
    )
