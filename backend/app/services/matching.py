"""Daily recommendations and like/skip handling."""

from __future__ import annotations

import json
from datetime import timedelta

from sqlalchemy import delete, select, type_coerce
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.db import VECTOR_DIM, utcnow
from app.errors import conflict, forbidden
from app.models import MatchAction, Profile, Recommendation, User
from app.schemas import DailyMatchesResponse, MatchActionResponse, MatchCard
from app.services import heuristic
from app.services.cache import CacheBackend
from app.services.chat import conversation_out, get_or_create_conversation
from app.services.embedding import cosine_similarity, profile_embedding
from app.services.llm import LLMClient
from app.services.profile import profile_fingerprint, public_profile
from app.services.safety import blocked_ids, is_blocked_between, require_target
from app.services.seed import ensure_demo_like
from app.ws.manager import ConnectionManager

CANDIDATE_POOL = 200

COPY_SYSTEM = (
    "你是「轻遇」的推荐文案助手。根据两位用户的资料，用简体中文写出温暖自然的同频理由和破冰话题。"
    '输出 JSON 数组，每项为 {"id": 候选人id, "match_reason": "不超过50字", "icebreaker": "不超过40字的开场白"}。'
)


def today(settings: Settings) -> str:
    return (utcnow() + timedelta(hours=settings.timezone_offset_hours)).date().isoformat()


def cache_key(user_id: int, day: str) -> str:
    return f"qingyu:matches:{user_id}:{day}"


def passes_filters(me: Profile, peer: Profile) -> bool:
    if not me.age_min <= peer.age <= me.age_max:
        return False
    if me.gender_preference != "any" and peer.gender != me.gender_preference:
        return False
    return True


def score_pair(me: Profile, peer: Profile) -> tuple[float, float]:
    """Return (match_score 0..100, cosine similarity 0..1)."""
    similarity = cosine_similarity(me.embedding or profile_embedding(me), peer.embedding or profile_embedding(peer))
    score = similarity * 45

    mine = [*me.interests, *me.tags]
    shared = heuristic.shared_interests(mine, [*peer.interests, *peer.tags])
    if not mine:
        score += 8
    else:
        score += min(1.0, len(shared) / max(1, min(len(set(mine)), 4))) * 20

    preferred_city = me.filter_city or me.city
    if not preferred_city:
        score += 10
    elif peer.city == preferred_city:
        score += 20
    else:
        score += 0 if me.same_city_preferred else 10

    score += max(0.0, 15 - abs(peer.age - me.age))
    return round(max(0.0, min(100.0, score)), 1), round(similarity, 4)


async def _excluded_ids(session: AsyncSession, user_id: int) -> set[int]:
    acted = set(
        (await session.execute(select(MatchAction.target_id).where(MatchAction.actor_id == user_id))).scalars()
    )
    return acted | await blocked_ids(session, user_id) | {user_id}


async def _candidates(session: AsyncSession, me: Profile, excluded: set[int], settings: Settings) -> list[Profile]:
    query = select(Profile).join(User, User.id == Profile.user_id).where(
        Profile.user_id.not_in(excluded),
        Profile.onboarding_completed.is_(True),
        Profile.age >= me.age_min,
        Profile.age <= me.age_max,
        User.deleted_at.is_(None),
    )
    if me.gender_preference != "any":
        query = query.where(Profile.gender == me.gender_preference)

    if settings.is_postgres and me.embedding:
        from pgvector.sqlalchemy import Vector

        column = type_coerce(Profile.embedding, Vector(VECTOR_DIM))
        nearest = (
            query.with_only_columns(Profile.user_id)
            .where(Profile.embedding.is_not(None))
            .order_by(column.cosine_distance(list(me.embedding)))
            .limit(CANDIDATE_POOL)
        )
        ids = set((await session.execute(nearest)).scalars())
        preferred_city = me.filter_city or me.city
        if preferred_city and me.same_city_preferred:
            local = await session.execute(query.where(Profile.city == preferred_city).limit(50))
            ids |= {p.user_id for p in local.scalars()}
        if not ids:
            return []
        query = select(Profile).where(Profile.user_id.in_(ids))
    else:
        query = query.limit(2000)
    return list((await session.execute(query)).scalars())


def _brief(p: Profile) -> dict:
    return {
        "id": p.user_id, "nickname": p.nickname, "age": p.age, "city": p.city, "bio": p.bio,
        "interests": p.interests, "communication_style": p.communication_style,
        "values": p.values, "looking_for": p.looking_for,
    }


async def _generate_copy(llm: LLMClient, me: Profile, ranked: list[tuple[Profile, float, float]]) -> dict[int, tuple[str, str]]:
    copy = {p.user_id: (heuristic.match_reason(me, p, s), heuristic.icebreaker(me, p)) for p, s, _ in ranked}
    if llm.enabled and ranked:
        prompt = json.dumps({"me": _brief(me), "candidates": [_brief(p) for p, _, _ in ranked]}, ensure_ascii=False)
        data = await llm.chat_json(COPY_SYSTEM, prompt, max_tokens=1200)
        if isinstance(data, dict):
            data = data.get("matches") or data.get("items") or []
        if isinstance(data, list):
            for item in data:
                if not isinstance(item, dict):
                    continue
                try:
                    pid = int(item.get("id"))
                except (TypeError, ValueError):
                    continue
                reason, ice = item.get("match_reason"), item.get("icebreaker")
                if pid in copy and isinstance(reason, str) and isinstance(ice, str) and reason.strip() and ice.strip():
                    copy[pid] = (reason.strip()[:200], ice.strip()[:200])
    return copy


def _card(me: Profile, peer: Profile, rec: dict) -> MatchCard:
    return MatchCard(
        **public_profile(peer).model_dump(),
        target_user_id=peer.user_id,
        match_score=rec["match_score"],
        similarity=rec["similarity"],
        shared_interests=heuristic.shared_interests([*me.interests, *me.tags], [*peer.interests, *peer.tags]),
        match_reason=rec["match_reason"],
        icebreaker=rec["icebreaker"],
    )


def _daily_response(day: str, batch: int, cached: bool, cards: list[MatchCard]) -> DailyMatchesResponse:
    return DailyMatchesResponse(date=day, batch=batch, cached=cached, exhausted=not cards, items=cards)


def _rec_dict(rec: Recommendation) -> dict:
    return {
        "target_id": rec.target_id, "match_score": rec.match_score, "similarity": rec.similarity,
        "match_reason": rec.match_reason, "icebreaker": rec.icebreaker,
    }


async def _render(session: AsyncSession, me: Profile, recs: list[dict], excluded: set[int], limit: int) -> list[MatchCard]:
    ids = [r["target_id"] for r in recs if r["target_id"] not in excluded]
    if not ids:
        return []
    peers = {p.user_id: p for p in (await session.execute(select(Profile).where(Profile.user_id.in_(ids)))).scalars()}
    cards = []
    for rec in recs:
        peer = peers.get(rec["target_id"])
        if peer is not None and passes_filters(me, peer):
            cards.append(_card(me, peer, rec))
    return cards[:limit]


async def daily_matches(
    session: AsyncSession,
    user: User,
    settings: Settings,
    cache: CacheBackend,
    llm: LLMClient,
    *,
    limit: int | None = None,
    refresh: bool = False,
) -> DailyMatchesResponse:
    limit = limit or settings.daily_match_limit
    me = user.profile
    day = today(settings)
    key = cache_key(user.id, day)
    fingerprint = profile_fingerprint(me)
    excluded = await _excluded_ids(session, user.id)

    if not refresh:
        cached = await cache.get(key)
        if cached and cached.get("fingerprint") == fingerprint:
            cards = await _render(session, me, cached["recs"], excluded, limit)
            return _daily_response(day, cached["batch"], True, cards)

    stored = list(
        (
            await session.execute(
                select(Recommendation)
                .where(Recommendation.user_id == user.id, Recommendation.day == day)
                .order_by(Recommendation.batch, Recommendation.rank)
            )
        ).scalars()
    )
    batch = stored[-1].batch if stored else 0
    current = [r for r in stored if r.batch == batch]

    if current and not refresh and current[0].fingerprint == fingerprint:
        recs = [_rec_dict(r) for r in current]
        await cache.set(key, {"fingerprint": fingerprint, "batch": batch, "recs": recs}, settings.match_cache_ttl_seconds)
        cards = await _render(session, me, recs, excluded, limit)
        return _daily_response(day, batch, True, cards)

    seen = {r.target_id for r in stored}
    advance = refresh and bool(current) and current[0].fingerprint == fingerprint
    if advance:
        batch += 1
        skip = excluded | seen
    else:
        if stored:
            await session.execute(delete(Recommendation).where(Recommendation.user_id == user.id, Recommendation.day == day))
        batch = 0
        skip = excluded

    pool = await _candidates(session, me, skip, settings)
    if advance and len(pool) < 3 and seen:
        # Not enough unseen people left: recycle earlier batches of the day.
        await session.execute(delete(Recommendation).where(Recommendation.user_id == user.id, Recommendation.day == day))
        pool = await _candidates(session, me, excluded, settings)

    ranked = sorted(((p, *score_pair(me, p)) for p in pool), key=lambda t: (-t[1], t[0].user_id))
    preferred_city = me.filter_city or me.city
    if me.same_city_preferred and preferred_city:
        local = [t for t in ranked if t[0].city == preferred_city]
        if len(local) >= 3:
            ranked = local + [t for t in ranked if t[0].city != preferred_city]
    ranked = ranked[:5]

    copy = await _generate_copy(llm, me, ranked)
    rows = [
        Recommendation(
            user_id=user.id, target_id=p.user_id, day=day, batch=batch, rank=i, fingerprint=fingerprint,
            match_score=s, similarity=sim, match_reason=copy[p.user_id][0], icebreaker=copy[p.user_id][1],
        )
        for i, (p, s, sim) in enumerate(ranked)
    ]
    session.add_all(rows)
    if settings.demo_auto_like:
        await ensure_demo_like(session, user.id, [p.user_id for p, _, _ in ranked])
    try:
        await session.commit()
    except IntegrityError:
        await session.rollback()
        raise conflict("推荐正在生成中，请稍后重试", "matches_busy")
    recs = [_rec_dict(r) for r in rows]
    await cache.set(key, {"fingerprint": fingerprint, "batch": batch, "recs": recs}, settings.match_cache_ttl_seconds)
    cards = [_card(me, p, rec) for (p, _, _), rec in zip(ranked, recs)][:limit]
    return _daily_response(day, batch, False, cards)


async def invalidate_matches(cache: CacheBackend, settings: Settings, user_id: int) -> None:
    await cache.delete(cache_key(user_id, today(settings)))


async def _copy_for(session: AsyncSession, me: Profile, peer: Profile) -> tuple[str, str]:
    rec = (
        await session.execute(
            select(Recommendation)
            .where(Recommendation.user_id == me.user_id, Recommendation.target_id == peer.user_id)
            .order_by(Recommendation.id.desc())
            .limit(1)
        )
    ).scalars().first()
    if rec is not None:
        return rec.match_reason, rec.icebreaker
    score, _ = score_pair(me, peer)
    return heuristic.match_reason(me, peer, score), heuristic.icebreaker(me, peer)


async def act_on_match(
    session: AsyncSession,
    user: User,
    target_id: int,
    action: str,
    manager: ConnectionManager,
) -> MatchActionResponse:
    user_id = user.id
    target = await require_target(session, user_id, target_id)
    if await is_blocked_between(session, user.id, target_id):
        raise forbidden("无法与该用户互动", "user_blocked")

    existing = (
        await session.execute(
            select(MatchAction).where(MatchAction.actor_id == user.id, MatchAction.target_id == target_id)
        )
    ).scalars().first()
    if existing is not None and existing.action != action:
        raise conflict("你已经处理过这位用户了", "already_handled")
    if existing is None:
        session.add(MatchAction(actor_id=user.id, target_id=target_id, action=action))
        try:
            await session.flush()
        except IntegrityError as exc:
            await session.rollback()
            raise conflict("你已经处理过这位用户了", "already_handled") from exc

    if action == "skip":
        await session.commit()
        return MatchActionResponse(target_user_id=target_id, action=action, mutual_match=False, message="已跳过")

    # Commit the like first so a concurrent reciprocal like is observed by at least one side.
    await session.commit()
    reciprocal = (
        await session.execute(
            select(MatchAction.id).where(
                MatchAction.actor_id == target_id, MatchAction.target_id == user.id, MatchAction.action == "like"
            )
        )
    ).first()
    if reciprocal is None:
        return MatchActionResponse(
            target_user_id=target_id, action=action, mutual_match=False, message="已发送「想认识」，等待对方回应"
        )

    reason, ice = await _copy_for(session, user.profile, target.profile)
    try:
        conversation, created = await get_or_create_conversation(session, user.id, target_id, ice, reason)
        await session.commit()
    except IntegrityError:
        await session.rollback()
        conversation, created = await get_or_create_conversation(session, user_id, target_id, ice, reason)
    out = await conversation_out(session, conversation, user_id)
    if created:
        peer_view = await conversation_out(session, conversation, target_id)
        for uid, view in ((target_id, peer_view), (user_id, out)):
            payload = {
                "type": "new_match",
                "conversation_id": view.id,
                "conversation": view.model_dump(mode="json"),
            }
            await manager.push([uid], payload)
    return MatchActionResponse(
        target_user_id=target_id, action=action, mutual_match=True,
        conversation_id=conversation.id, icebreaker=conversation.icebreaker,
        match_reason=conversation.match_reason, peer=out.peer, conversation=out,
        message="你们互相喜欢，开始聊天吧！",
    )
