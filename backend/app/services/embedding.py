"""Deterministic preference embeddings built from interests, tags and persona text."""

from __future__ import annotations

import hashlib
import math
import re
from collections.abc import Iterable

from app.db import VECTOR_DIM

# Semantic buckets: related interests share a dimension so 徒步 ≈ 露营.
CATEGORIES: dict[str, tuple[str, ...]] = {
    "outdoor": ("徒步", "露营", "登山", "爬山", "攀岩", "滑雪", "潜水", "冲浪", "骑行", "户外", "旅行", "旅伴"),
    "sport": ("跑步", "健身", "瑜伽", "羽毛球", "篮球", "网球", "足球", "游泳", "街舞", "滑板", "运动", "晨跑"),
    "food": ("美食", "厨艺", "做饭", "烘焙", "咖啡", "茶", "饭搭子", "干饭", "火锅", "探店"),
    "reading": ("读书", "阅读", "写作", "小说", "科幻", "历史", "书单", "书店"),
    "screen": ("电影", "独立电影", "追剧", "动漫", "纪录片", "话剧", "脱口秀"),
    "music": ("音乐", "吉他", "钢琴", "爵士", "古典音乐", "唱歌", "演唱会", "livehouse"),
    "art": ("设计", "绘画", "摄影", "展览", "博物馆", "插画", "手工", "花艺", "手帐"),
    "tech": ("编程", "代码", "科技", "人工智能", "学习", "成长", "天文"),
    "social_games": ("桌游", "剧本杀", "游戏", "密室", "狼人杀"),
    "pets": ("猫", "狗", "宠物", "园艺", "植物"),
    "audio": ("播客", "电台"),
    "public_good": ("志愿者", "公益"),
    "slow": ("慢热", "安静", "内向", "陪伴", "文字"),
    "lively": ("外向", "活泼", "幽默", "轻松", "开朗"),
    "direct": ("直球", "坦诚", "直接", "真诚"),
    "deep": ("深度", "深入", "灵魂", "长聊", "交流"),
}

CATEGORY_INDEX = {name: i for i, name in enumerate(CATEGORIES)}
HASH_OFFSET = len(CATEGORIES)
HASH_DIMS = VECTOR_DIM - HASH_OFFSET

_SPLIT = re.compile(r"[\s,，。！？、；：;:!?.\"'“”‘’（）()\[\]【】/|]+")


def _bucket(token: str) -> int:
    digest = hashlib.blake2b(token.encode("utf-8"), digest_size=4).digest()
    return HASH_OFFSET + int.from_bytes(digest, "big") % HASH_DIMS


def _add_token(vec: list[float], token: str, weight: float) -> None:
    token = token.strip().lower()
    if not token:
        return
    vec[_bucket(token)] += weight
    for name, words in CATEGORIES.items():
        if any(w in token or (len(token) >= 2 and token in w) for w in words):
            vec[CATEGORY_INDEX[name]] += weight * 1.5


def _add_text(vec: list[float], text: str, weight: float) -> None:
    if not text:
        return
    lowered = text.lower()
    for name, words in CATEGORIES.items():
        hits = sum(1 for w in words if w in lowered)
        if hits:
            vec[CATEGORY_INDEX[name]] += weight * min(hits, 3)
    for piece in _SPLIT.split(lowered):
        if 2 <= len(piece) <= 8:
            vec[_bucket(piece)] += weight * 0.3


def normalize(vec: Iterable[float]) -> list[float]:
    values = [float(v) for v in vec]
    norm = math.sqrt(sum(v * v for v in values))
    if norm == 0:
        # A tiny uniform vector keeps cosine distance defined in pgvector.
        values = [1.0] * VECTOR_DIM
        norm = math.sqrt(VECTOR_DIM)
    return [round(v / norm, 6) for v in values]


def build_embedding(
    interests: Iterable[str] = (),
    tags: Iterable[str] = (),
    values: Iterable[str] = (),
    communication_style: str = "",
    looking_for: str = "",
    bio: str = "",
    preference_summary: str = "",
) -> list[float]:
    vec = [0.0] * VECTOR_DIM
    seen: set[str] = set()
    for token in interests:
        if token not in seen:
            seen.add(token)
            _add_token(vec, token, 1.0)
    for token in tags:
        if token not in seen:
            seen.add(token)
            _add_token(vec, token, 0.7)
    for token in values:
        _add_token(vec, token, 0.8)
        _add_text(vec, token, 0.4)
    _add_text(vec, communication_style, 0.8)
    _add_text(vec, looking_for, 0.8)
    _add_text(vec, preference_summary, 0.4)
    _add_text(vec, bio, 0.3)
    return normalize(vec)


def profile_embedding(profile) -> list[float]:
    return build_embedding(
        interests=profile.interests or [],
        tags=profile.tags or [],
        values=profile.values or [],
        communication_style=profile.communication_style or "",
        looking_for=profile.looking_for or "",
        bio=profile.bio or "",
        preference_summary=profile.preference_summary or "",
    )


def cosine_similarity(a: list[float] | None, b: list[float] | None) -> float:
    if not a or not b or len(a) != len(b):
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0 or nb == 0:
        return 0.0
    return max(0.0, min(1.0, dot / (na * nb)))
