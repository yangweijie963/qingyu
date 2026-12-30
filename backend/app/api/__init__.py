from fastapi import APIRouter

from app.api import account, auth, chat, matches, profile, safety

api_router = APIRouter()
for module in (auth, account, profile, matches, chat, safety):
    api_router.include_router(module.router)
