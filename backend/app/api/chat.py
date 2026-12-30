from fastapi import APIRouter, Depends, File, Form, Query, UploadFile, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import (
    ConversationOut,
    MarkReadRequest,
    MarkReadResponse,
    MessageCreate,
    MessageList,
    MessageOut,
)
from app.services.chat import list_conversations, list_messages, mark_conversation_read, send_image_message, send_message

router = APIRouter(prefix="/conversations", tags=["chat"])


@router.get("", response_model=list[ConversationOut])
async def conversations(user: User = Depends(get_current_user), session: AsyncSession = Depends(get_session)):
    return await list_conversations(session, user.id)


@router.get("/{conversation_id}/messages", response_model=MessageList)
async def messages(
    conversation_id: int,
    limit: int = Query(default=50, ge=1, le=200),
    before_id: int | None = Query(default=None, ge=1),
    after_id: int | None = Query(default=None, ge=0),
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
):
    return await list_messages(session, conversation_id, user.id, limit=limit, before_id=before_id, after_id=after_id)


@router.post("/{conversation_id}/messages", response_model=MessageOut, status_code=status.HTTP_201_CREATED)
async def post_message(
    conversation_id: int,
    data: MessageCreate,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    message, _ = await send_message(
        session,
        conversation_id,
        user.id,
        data.content,
        settings=container.settings,
        manager=container.manager,
        llm=container.llm,
        client_msg_id=data.client_msg_id,
    )
    return message


@router.post("/{conversation_id}/images", response_model=MessageOut, status_code=status.HTTP_201_CREATED)
async def post_image(
    conversation_id: int,
    file: UploadFile = File(..., description="JPEG / PNG / WebP 聊天图片"),
    client_msg_id: str | None = Form(default=None),
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    raw = await file.read()
    return await send_image_message(
        session,
        conversation_id,
        user.id,
        raw,
        settings=container.settings,
        manager=container.manager,
        content_type=file.content_type,
        client_msg_id=client_msg_id,
    )


@router.post("/{conversation_id}/read", response_model=MarkReadResponse)
async def mark_read(
    conversation_id: int,
    data: MarkReadRequest | None = None,
    user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_session),
):
    body = data or MarkReadRequest()
    conversation, unread = await mark_conversation_read(
        session, conversation_id, user.id, message_id=body.message_id
    )
    return MarkReadResponse(
        conversation_id=conversation.id,
        last_read_msg_id=conversation.last_read_msg_id_of(user.id),
        unread_count=unread,
    )
