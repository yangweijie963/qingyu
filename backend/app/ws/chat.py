"""WebSocket chat endpoint."""

from __future__ import annotations

import json

from fastapi import APIRouter, Query, WebSocket, WebSocketDisconnect
from pydantic import ValidationError

from app.errors import AppError
from app.schemas import MessageCreate
from app.services.auth import get_user_by_token
from app.services.chat import message_event, send_message

router = APIRouter()


def _error(detail: str, code: str = "error", client_msg_id: str | None = None) -> dict:
    return {"type": "error", "code": code, "detail": detail, "client_msg_id": client_msg_id}


@router.websocket("/ws/chat")
async def chat_socket(websocket: WebSocket, token: str | None = Query(default=None)):
    container = websocket.app.state.container
    if not token:
        header = websocket.headers.get("authorization", "")
        if header.lower().startswith("bearer "):
            token = header[7:].strip()
    await websocket.accept()
    try:
        if not token:
            raise AppError(401, "请先登录", "missing_token")
        async with container.db.sessionmaker() as session:
            user = await get_user_by_token(session, token, container.settings)
            user_id = user.id
    except AppError as exc:
        await websocket.send_json(_error(exc.detail, exc.code))
        await websocket.close(code=4401)
        return

    conn = container.manager.register(websocket, user_id)
    try:
        await conn.send({"type": "connected", "user_id": str(user_id)})
        while True:
            raw = await websocket.receive()
            if raw["type"] == "websocket.disconnect":
                break
            text = raw.get("text")
            if text is None:
                await conn.send(_error("仅支持 JSON 文本消息", "invalid_payload"))
                continue
            try:
                payload = json.loads(text)
            except ValueError:
                await conn.send(_error("消息格式错误，需要 JSON", "invalid_json"))
                continue
            if not isinstance(payload, dict):
                await conn.send(_error("消息格式错误", "invalid_payload"))
                continue

            kind = payload.get("type", "message")
            if kind == "ping":
                await conn.send({"type": "pong"})
                continue
            if kind not in ("message", "send", "chat.message"):
                await conn.send(_error(f"不支持的消息类型：{kind}", "unsupported_type"))
                continue

            client_msg_id = payload.get("client_msg_id")
            try:
                conversation_id = int(payload.get("conversation_id"))
                data = MessageCreate(content=payload.get("content") or "", client_msg_id=client_msg_id)
            except (TypeError, ValueError, ValidationError):
                await conn.send(_error("会话 ID 或消息内容无效", "invalid_message", client_msg_id if isinstance(client_msg_id, str) else None))
                continue

            try:
                async with container.db.sessionmaker() as session:
                    message, reply = await send_message(
                        session,
                        conversation_id,
                        user_id,
                        data.content,
                        settings=container.settings,
                        manager=container.manager,
                        llm=container.llm,
                        client_msg_id=data.client_msg_id,
                        origin=conn.id,
                    )
            except AppError as exc:
                await conn.send(_error(exc.detail, exc.code, data.client_msg_id))
                continue

            await conn.send(message_event(message, "ack"))
            if reply is not None:
                await conn.send(message_event(reply))
    except (WebSocketDisconnect, RuntimeError):
        pass
    finally:
        container.manager.unregister(conn)
