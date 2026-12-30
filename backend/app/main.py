"""FastAPI application factory."""

from __future__ import annotations

import logging
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles
from starlette.exceptions import HTTPException as StarletteHTTPException

from app import __version__
from app.api import api_router
from app.api.deps import Container
from app.config import Settings, get_settings
from app.db import Database
from app.errors import AppError
from app.services.avatar import ensure_avatar_dir
from app.services.cache import build_cache
from app.services.llm import LLMClient
from app.services.seed import seed_demo_users
from app.ws.chat import router as ws_router
from app.ws.manager import ConnectionManager

logger = logging.getLogger("qingyu")

FIELD_NAMES = {
    "password": "密码",
    "username": "用户名",
    "phone": "手机号",
    "nickname": "昵称",
    "age": "年龄",
    "age_min": "最小年龄",
    "age_max": "最大年龄",
    "content": "消息内容",
    "message": "消息内容",
    "action": "操作",
    "target_user_id": "目标用户",
    "reason": "举报原因",
    "limit": "数量",
    "conversation_id": "会话编号",
    "file": "头像文件",
}

HTTP_MESSAGES = {404: "接口不存在", 405: "不支持的请求方法", 401: "请先登录", 403: "没有权限"}


def _validation_message(error: dict) -> str:
    loc = [str(p) for p in error.get("loc", ()) if p not in ("body", "query", "path")]
    field = loc[-1] if loc else ""
    name = FIELD_NAMES.get(field, field or "请求参数")
    kind = error.get("type", "")
    ctx = error.get("ctx") or {}
    if kind == "value_error":
        return str(ctx.get("error") or error.get("msg", "参数无效"))
    if kind == "missing":
        return f"缺少{name}"
    if kind == "string_too_short":
        return f"{name}至少需要 {ctx.get('min_length')} 个字符"
    if kind == "string_too_long":
        return f"{name}不能超过 {ctx.get('max_length')} 个字符"
    if kind == "greater_than_equal":
        return f"{name}不能小于 {ctx.get('ge')}"
    if kind == "less_than_equal":
        return f"{name}不能大于 {ctx.get('le')}"
    if kind == "literal_error":
        return f"{name}取值无效"
    if kind == "json_invalid":
        return "请求体不是合法的 JSON"
    return f"{name}格式不正确"


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or get_settings()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        db = Database(settings)
        cache = build_cache(settings)
        manager = ConnectionManager(cache)
        container = Container(settings=settings, db=db, cache=cache, llm=LLMClient(settings), manager=manager)
        app.state.container = container
        ensure_avatar_dir(settings)
        await db.init()
        await manager.start()
        if settings.seed_demo_users:
            async with db.sessionmaker() as session:
                await seed_demo_users(session, settings)
        logger.info(
            "Qingyu backend started (env=%s, db=%s, cache=%s)",
            settings.app_env,
            "sqlite" if settings.is_sqlite else "postgres",
            cache.name,
        )
        try:
            yield
        finally:
            await cache.close()
            await db.dispose()

    app = FastAPI(title=settings.app_name, version=__version__, lifespan=lifespan)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origin_list,
        allow_credentials=False,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    @app.exception_handler(AppError)
    async def _app_error(_: Request, exc: AppError):
        headers = {"WWW-Authenticate": "Bearer"} if exc.status_code == 401 else None
        return JSONResponse({"detail": exc.detail, "code": exc.code}, status_code=exc.status_code, headers=headers)

    @app.exception_handler(RequestValidationError)
    async def _validation_error(_: Request, exc: RequestValidationError):
        errors = exc.errors()
        detail = _validation_message(errors[0]) if errors else "请求参数无效"
        return JSONResponse(
            {
                "detail": detail,
                "code": "validation_error",
                "errors": [{"field": ".".join(map(str, e.get("loc", ()))), "message": _validation_message(e)} for e in errors],
            },
            status_code=422,
        )

    @app.exception_handler(StarletteHTTPException)
    async def _http_error(_: Request, exc: StarletteHTTPException):
        detail = HTTP_MESSAGES.get(exc.status_code, str(exc.detail))
        return JSONResponse({"detail": detail, "code": f"http_{exc.status_code}"}, status_code=exc.status_code)

    @app.exception_handler(Exception)
    async def _unexpected(_: Request, exc: Exception):
        logger.exception("Unhandled error", exc_info=exc)
        return JSONResponse({"detail": "服务器开小差了，请稍后重试", "code": "internal_error"}, status_code=500)

    @app.get("/health", tags=["health"])
    @app.get(f"{settings.api_prefix}/health", tags=["health"], include_in_schema=False)
    async def health(request: Request):
        container: Container = request.app.state.container
        try:
            await container.db.ping()
            await container.cache.ping()
        except Exception:
            logger.exception("Health check failed")
            return JSONResponse({"status": "degraded", "detail": "依赖服务不可用"}, status_code=503)
        return {
            "status": "ok",
            "version": __version__,
            "env": settings.app_env,
            "mode": "local" if settings.is_local else "docker",
            "database": "sqlite" if settings.is_sqlite else "postgres",
            "cache": container.cache.name,
            "llm": "enabled" if container.llm.enabled else "heuristic",
        }

    @app.get("/healthz", tags=["health"])
    async def healthz():
        """Liveness probe — process is up."""
        return {"status": "ok", "version": __version__}

    @app.get("/readyz", tags=["health"])
    async def readyz(request: Request):
        """Readiness probe — database connectivity."""
        container: Container = request.app.state.container
        try:
            await container.db.ping()
        except Exception:
            logger.exception("Readiness check failed")
            return JSONResponse({"status": "not_ready", "detail": "数据库不可用"}, status_code=503)
        return {
            "status": "ready",
            "version": __version__,
            "database": "sqlite" if settings.is_sqlite else "postgres",
        }

    upload_root = Path(settings.upload_root)
    upload_root.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads", StaticFiles(directory=str(upload_root)), name="uploads")

    app.include_router(api_router, prefix=settings.api_prefix)
    app.include_router(ws_router)
    app.include_router(ws_router, prefix=settings.api_prefix)
    return app


def __getattr__(name: str):
    # Build the module-level app lazily so importing create_app has no side effects.
    if name == "app":
        global app
        app = create_app()
        return app
    raise AttributeError(name)
