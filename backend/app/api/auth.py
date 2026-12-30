from fastapi import APIRouter, Depends, Request, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import Container, get_container, get_current_user, get_session
from app.models import User
from app.schemas import (
    LoginRequest,
    RegisterRequest,
    SmsLoginRequest,
    SmsSendRequest,
    SmsSendResponse,
    TokenResponse,
    UserOut,
)
from app.services.auth import authenticate, register_user, token_response, user_out
from app.services.moderation import assert_clean_text
from app.services.ratelimit import limit_auth
from app.services.sms import login_with_sms, send_sms_code

router = APIRouter(prefix="/auth", tags=["auth"])


def _client_ip(request: Request) -> str:
    forwarded = request.headers.get("x-forwarded-for", "")
    if forwarded:
        return forwarded.split(",")[0].strip() or "unknown"
    if request.client:
        return request.client.host or "unknown"
    return "unknown"


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register(
    data: RegisterRequest,
    request: Request,
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    await limit_auth(container.cache, container.settings, f"reg:{_client_ip(request)}")
    if data.nickname:
        data.nickname = assert_clean_text(
            data.nickname, container.settings, field="昵称", code="nickname_blocked"
        )
    user = await register_user(session, data, container.settings)
    return token_response(user, container.settings)


@router.post("/login", response_model=TokenResponse)
async def login(
    data: LoginRequest,
    request: Request,
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    await limit_auth(container.cache, container.settings, f"login:{_client_ip(request)}:{data.identifier}")
    user = await authenticate(session, data)
    return token_response(user, container.settings)


@router.post("/sms/send", response_model=SmsSendResponse)
async def sms_send(
    data: SmsSendRequest,
    container: Container = Depends(get_container),
):
    return await send_sms_code(container.cache, container.settings, data)


@router.post("/sms/login", response_model=TokenResponse)
async def sms_login(
    data: SmsLoginRequest,
    request: Request,
    session: AsyncSession = Depends(get_session),
    container: Container = Depends(get_container),
):
    await limit_auth(container.cache, container.settings, f"smslogin:{_client_ip(request)}:{data.phone}")
    return await login_with_sms(session, container.cache, container.settings, data)


@router.get("/me", response_model=UserOut)
async def me(user: User = Depends(get_current_user)):
    return user_out(user)
