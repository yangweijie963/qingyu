"""3–5 turn onboarding conversation and persona extraction."""

from __future__ import annotations

import json

from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.errors import bad_request
from app.models import OnboardingSession, Profile, User
from app.schemas import OnboardingRequest, OnboardingResponse, clean_tags, normalize_gender
from app.services import heuristic
from app.services.llm import LLMClient
from app.services.profile import profile_out, refresh_embedding

MIN_TURNS = 3
MAX_TURNS = 5

CHAT_SYSTEM = (
    "你是「轻遇」的 AI 小助手，正在通过轻松的中文对话了解新用户，以便生成「同频名片」。"
    "每次回复先用一句话自然回应用户，再提出一个新问题。语气温暖、简洁，不超过 60 字。"
    "依次了解：兴趣爱好、沟通风格、想认识什么样的朋友、所在城市/年龄/性别、看重的价值观。"
)

EXTRACT_SYSTEM = (
    "你是「轻遇」的画像分析助手。根据对话提取用户的同频名片，输出 JSON 对象，字段："
    "city(string), age(int|null), gender(male|female|other|null), bio(string), interests(string[]), "
    "tags(string[]), communication_style(string), values(string[]), looking_for(string), "
    "preference_summary(string)。所有文本使用简体中文，未提及的信息填 null 或空数组。"
)


def _existing(profile: Profile) -> dict:
    return {
        "city": profile.city,
        "age": profile.age,
        "gender": profile.gender,
        "interests": list(profile.interests or []),
        "communication_style": profile.communication_style,
        "looking_for": profile.looking_for,
        "values": list(profile.values or []),
    }


def _merge_llm_persona(base: dict, data: dict) -> dict:
    merged = dict(base)
    for key, limit in (
        ("city", 32), ("bio", 500), ("communication_style", 200), ("looking_for", 200), ("preference_summary", 500),
    ):
        value = data.get(key)
        if isinstance(value, str) and value.strip():
            merged[key] = value.strip()[:limit]
    for key in ("interests", "tags", "values"):
        value = data.get(key)
        if isinstance(value, (list, str)):
            tags = clean_tags(value)
            if tags:
                merged[key] = tags
    age = data.get("age")
    if isinstance(age, (int, float)) and 18 <= int(age) <= 80:
        merged["age"] = int(age)
    gender = data.get("gender")
    if isinstance(gender, str) and gender.strip():
        try:
            merged["gender"] = normalize_gender(gender, allow_any=False)
        except ValueError:
            pass
    return merged


async def extract_persona(llm: LLMClient, turns: list[dict], profile: Profile) -> tuple[dict, str]:
    answers = [t["content"] for t in turns if t["role"] == "user"]
    persona = heuristic.extract_persona(answers, _existing(profile))
    if llm.enabled:
        transcript = json.dumps(turns, ensure_ascii=False)
        data = await llm.chat_json(EXTRACT_SYSTEM, f"对话记录：{transcript}")
        if isinstance(data, dict):
            return _merge_llm_persona(persona, data), "llm"
    return persona, "heuristic"


async def _ask(llm: LLMClient, turns: list[dict], index: int) -> tuple[str, str]:
    last = next((t["content"] for t in reversed(turns) if t["role"] == "user"), "")
    if llm.enabled:
        topic = heuristic.ONBOARDING_QUESTIONS[min(index, MAX_TURNS - 1)]
        history = [{"role": "user", "content": "你好，我刚注册，请开始和我聊聊。"}, *turns]
        reply = await llm.chat(
            f"{CHAT_SYSTEM}\n本轮请围绕这个问题展开：{topic}", history, max_tokens=200
        )
        if reply:
            return reply[:500], "llm"
    return heuristic.next_question(index, last), "heuristic"


def _response(
    reply: str, turns: list[dict], total: int, source: str, profile: Profile | None = None
) -> OnboardingResponse:
    answered = sum(1 for t in turns if t["role"] == "user")
    completed = profile is not None
    return OnboardingResponse(
        reply=reply,
        assistant_message=reply,
        turn=answered,
        total_turns=total,
        completed=completed,
        done=completed,
        can_finish=not completed and answered >= MIN_TURNS,
        source=source,
        turns=turns,
        persona=profile_out(profile) if completed else None,
        embedding=list(profile.embedding or []) if completed else None,
    )


async def _complete(
    session: AsyncSession, state: OnboardingSession, profile: Profile, turns: list[dict], total: int, llm: LLMClient
) -> OnboardingResponse:
    persona, source = await extract_persona(llm, turns, profile)
    for key, value in persona.items():
        setattr(profile, key, value)
    profile.onboarding_completed = True
    refresh_embedding(profile)
    reply = f"谢谢你的分享，{profile.nickname}！我已经为你整理好「同频名片」，可以随时修改～"
    turns = [*turns, {"role": "assistant", "content": reply}]
    state.turns = turns
    state.completed = True
    await session.commit()
    return _response(reply, turns, total, source, profile)


async def _client_driven(
    session: AsyncSession, state: OnboardingSession, profile: Profile, data: OnboardingRequest, llm: LLMClient
) -> OnboardingResponse:
    """The client owns the transcript and decides when to finish."""
    turns = [t.model_dump() for t in data.messages or [] if t.content]
    answered = sum(1 for t in turns if t["role"] == "user")
    if data.finish:
        if answered == 0:
            raise bad_request("先聊几句再生成同频名片吧", "onboarding_too_short")
        return await _complete(session, state, profile, turns, MAX_TURNS, llm)
    reply, source = await _ask(llm, turns, answered)
    turns = [*turns, {"role": "assistant", "content": reply}]
    state.turns = turns
    state.completed = False
    await session.commit()
    return _response(reply, turns, MAX_TURNS, source)


async def onboarding_chat(
    session: AsyncSession, user: User, data: OnboardingRequest, settings: Settings, llm: LLMClient
) -> OnboardingResponse:
    profile = user.profile
    total = settings.onboarding_turns
    state = await session.get(OnboardingSession, user.id)
    message = data.message.strip()

    if data.nickname and data.nickname.strip():
        profile.nickname = data.nickname.strip()[:32]

    if state is None:
        state = OnboardingSession(user_id=user.id, turns=[], completed=False)
        session.add(state)

    if data.messages is not None:
        return await _client_driven(session, state, profile, data, llm)

    if data.reset or (state.completed and (message or not data.finish)):
        state.turns = []
        state.completed = False

    turns: list[dict] = list(state.turns or [])
    default_source = "llm" if llm.enabled else "heuristic"

    if state.completed:
        return _response(turns[-1]["content"] if turns else "", turns, total, default_source, profile)

    source = default_source
    if not turns:
        opening, source = await _ask(llm, [], 0)
        turns.append({"role": "assistant", "content": opening})

    if not message and not data.finish:
        # Start or resume: return the pending question.
        state.turns = turns
        await session.commit()
        return _response(turns[-1]["content"], turns, total, source)

    if message:
        turns.append({"role": "user", "content": message})
    answered = sum(1 for t in turns if t["role"] == "user")

    if data.finish and answered < MIN_TURNS:
        raise bad_request(f"至少聊满 {MIN_TURNS} 轮才能生成同频名片", "onboarding_too_short")

    if answered >= total or answered >= MAX_TURNS or data.finish:
        return await _complete(session, state, profile, turns, total, llm)

    reply, source = await _ask(llm, turns, answered)
    turns.append({"role": "assistant", "content": reply})
    state.turns = turns
    await session.commit()
    return _response(reply, turns, total, source)
