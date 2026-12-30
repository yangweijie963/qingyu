from __future__ import annotations

import asyncio
import json
import math

import httpx
import pytest
from sqlalchemy.dialects import postgresql, sqlite
from sqlalchemy.schema import CreateTable

from app.config import Settings, normalize_database_url
from app.db import VECTOR_DIM, Database
from app.errors import AppError
from app.models import Profile
from app.schemas import ProfileUpdate, RegisterRequest, clean_tags, normalize_gender
from app.services import heuristic
from app.services.auth import create_access_token, decode_access_token, hash_password, verify_password
from app.services.cache import MemoryCache, RedisCache, build_cache
from app.services.embedding import build_embedding, cosine_similarity
from app.services.llm import LLMClient, parse_json
from app.services.matching import passes_filters, score_pair
from app.services.seed import DEMO_USERS, seed_demo_users
from tests.conftest import make_settings


def profile(**kw) -> Profile:
    base = dict(
        user_id=1, nickname="测试", city="杭州", age=26, gender="female", bio="", interests=["读书"],
        tags=[], communication_style="慢热", values=["真诚"], looking_for="可以深度交流的朋友",
        preference_summary="", avatar_url="", filter_city="", same_city_preferred=True,
        age_min=18, age_max=45, gender_preference="any", onboarding_completed=True,
    )
    base.update(kw)
    p = Profile(**base)
    p.embedding = build_embedding(p.interests, p.tags, p.values, p.communication_style, p.looking_for)
    return p


def test_settings_modes(tmp_path):
    local = make_settings(tmp_path, redis_url="redis://localhost:6379/0")
    assert local.is_local and not local.use_redis
    assert isinstance(build_cache(local), MemoryCache)

    docker = make_settings(
        tmp_path, app_env="docker", database_url="postgresql://u:p@db/q", redis_url="redis://localhost:6379/0"
    )
    assert docker.is_postgres and docker.use_redis and not docker.is_local
    assert isinstance(build_cache(docker), RedisCache)

    sqlite_override = make_settings(tmp_path, app_env="docker", redis_url="redis://x")
    assert sqlite_override.is_local and not sqlite_override.use_redis
    assert normalize_database_url("sqlite:///a.db") == "sqlite+aiosqlite:///a.db"


def test_generated_jwt_secret_persists(tmp_path):
    first = make_settings(tmp_path, jwt_secret="")
    second = make_settings(tmp_path, jwt_secret="")
    assert len(first.jwt_secret) >= 32
    assert first.jwt_secret == second.jwt_secret
    assert (tmp_path / ".jwt_secret").exists()
    with pytest.raises(ValueError):
        make_settings(tmp_path, app_env="production", database_url="postgresql://u:p@db/q", jwt_secret="")


def test_settings_read_env(monkeypatch):
    monkeypatch.setenv("JWT_SECRET", "from-env-secret-0123456789abcdef0123")
    monkeypatch.setenv("LLM_API_KEY", "k")
    s = Settings(_env_file=None)
    assert s.jwt_secret == "from-env-secret-0123456789abcdef0123"
    assert s.llm_enabled


def test_password_and_jwt(settings):
    hashed = hash_password("密码abc123", rounds=4)
    assert hashed != "密码abc123"
    assert verify_password("密码abc123", hashed)
    assert not verify_password("wrong", hashed)
    assert not verify_password("x", "not-a-hash")
    token = create_access_token(42, settings)
    assert decode_access_token(token, settings) == 42
    with pytest.raises(AppError):
        decode_access_token(token + "x", settings)
    expired = settings.model_copy(update={"jwt_expire_minutes": -1})
    with pytest.raises(AppError) as exc:
        decode_access_token(create_access_token(1, expired), settings)
    assert exc.value.code == "token_expired"


def test_embedding_similarity():
    a = build_embedding(["徒步", "露营"])
    b = build_embedding(["爬山", "露营"])
    c = build_embedding(["编程", "游戏"])
    assert len(a) == VECTOR_DIM
    assert math.isclose(math.sqrt(sum(v * v for v in a)), 1.0, rel_tol=1e-3)
    assert a == build_embedding(["徒步", "露营"])
    assert cosine_similarity(a, b) > cosine_similarity(a, c)
    assert cosine_similarity(a, a) == pytest.approx(1.0, abs=1e-4)
    assert cosine_similarity(None, a) == 0.0
    assert any(build_embedding())


def test_vector_column_dialects():
    pg = str(CreateTable(Profile.__table__).compile(dialect=postgresql.dialect()))
    lite = str(CreateTable(Profile.__table__).compile(dialect=sqlite.dialect()))
    assert f"VECTOR({VECTOR_DIM})" in pg
    assert "embedding JSON" in lite


def test_heuristics():
    assert "读书" in heuristic.extract_interests("我喜欢看书")
    assert heuristic.extract_interests("喜欢独立电影") == ["独立电影"]
    assert heuristic.extract_interests("我喜欢拼图。") == ["拼图"]
    assert heuristic.extract_city("从成都搬到上海") == "成都"
    assert heuristic.extract_age("今年28岁") == 28
    assert heuristic.extract_age("100岁") is None
    assert heuristic.extract_gender("我是男生") == "male"
    assert heuristic.extract_gender("25岁，女") == "female"
    assert heuristic.extract_gender("想认识女生") is None
    assert heuristic.extract_gender_preference("想认识女生") == "female"
    assert heuristic.extract_style("我比较幽默") == "轻松幽默"
    assert heuristic.extract_looking_for("找个饭搭子") == "一起探索美食的饭搭子"
    assert "真诚" in heuristic.extract_values("希望对方真诚")
    persona = heuristic.extract_persona(["嗯", "嗯", "嗯"], {})
    assert persona["communication_style"] and persona["bio"] and persona["preference_summary"]


def test_matching_score_and_filters():
    me = profile()
    close = profile(user_id=2)
    far = profile(user_id=3, city="北京", age=40, interests=["编程"], communication_style="外向活泼",
                  looking_for="运动伙伴", values=["乐观积极"])
    assert score_pair(me, close)[0] > score_pair(me, far)[0]
    assert "读书" in heuristic.match_reason(me, close, 90)
    assert "读书" in heuristic.icebreaker(me, close)
    me.gender_preference = "male"
    assert not passes_filters(me, close)
    me.gender_preference = "any"
    me.age_max = 30
    assert not passes_filters(me, far)


def test_schema_normalization():
    assert normalize_gender("女", allow_any=False) == "female"
    assert normalize_gender("不限", allow_any=True) == "any"
    with pytest.raises(ValueError):
        normalize_gender("any", allow_any=False)
    assert clean_tags("咖啡, 读书，咖啡") == ["咖啡", "读书"]
    assert RegisterRequest(account="13800138000", password="123456").phone == "13800138000"
    assert RegisterRequest(account="alice", password="123456").username == "alice"
    changes = ProfileUpdate(filters={"city": "上海", "gender_preference": "男"}).changes()
    assert changes == {"filter_city": "上海", "gender_preference": "male"}


async def test_memory_cache_and_pubsub():
    cache = MemoryCache()
    await cache.set("k", {"a": 1}, ttl=10)
    assert await cache.get("k") == {"a": 1}
    await cache.delete("k")
    assert await cache.get("k") is None
    await cache.set("t", 1, ttl=0.01)
    await asyncio.sleep(0.02)
    assert await cache.get("t") is None
    received = []

    async def handler(payload):
        received.append(payload)

    await cache.subscribe("ch", handler)
    await cache.publish("ch", {"x": 1})
    assert received == [{"x": 1}]


async def test_llm_client(settings):
    assert await LLMClient(settings).chat("s", []) is None
    enabled = settings.model_copy(update={"llm_api_key": "k", "llm_base_url": "https://llm.test/v1/"})
    seen = {}

    def ok(request: httpx.Request):
        seen["url"] = str(request.url)
        seen["auth"] = request.headers["authorization"]
        seen["body"] = json.loads(request.content)
        return httpx.Response(200, json={"choices": [{"message": {"content": '```json\n{"a": 1}\n```'}}]})

    client = LLMClient(enabled, transport=httpx.MockTransport(ok))
    assert await client.chat_json("sys", "hi") == {"a": 1}
    assert seen["url"] == "https://llm.test/v1/chat/completions"
    assert seen["auth"] == "Bearer k"
    assert seen["body"]["model"] == enabled.llm_model

    failing = LLMClient(enabled, transport=httpx.MockTransport(lambda r: httpx.Response(500)))
    assert await failing.chat("s", []) is None
    assert parse_json('结果：{"b": 2} 完') == {"b": 2}
    assert parse_json("nope") is None


async def test_seed_idempotent(settings):
    db = Database(settings)
    await db.init()
    async with db.sessionmaker() as session:
        assert await seed_demo_users(session, settings) == len(DEMO_USERS)
        assert await seed_demo_users(session, settings) == 0
    await db.dispose()
    assert len(DEMO_USERS) >= 12
    assert {"北京", "上海", "深圳", "杭州", "成都"} <= {row[4] for row in DEMO_USERS}
