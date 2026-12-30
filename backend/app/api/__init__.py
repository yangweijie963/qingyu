from fastapi import APIRouter

from app.api import auth, chat, matches, profile, safety

api_router = APIRouter()
for module in (auth, profile, matches, chat, safety):
    api_router.include_router(module.router)
