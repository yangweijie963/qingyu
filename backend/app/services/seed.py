"""Idempotent demo user seeding."""

from __future__ import annotations

import asyncio
import logging
import secrets

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import Settings
from app.models import MatchAction, Profile, User
from app.services import heuristic
from app.services.auth import hash_password
from app.services.embedding import profile_embedding

logger = logging.getLogger(__name__)

# (key, nickname, age, gender, city, bio, interests, style, looking_for, values, auto_like)
DEMO_USERS = [
    ("p01", "晚风拾光", 27, "female", "杭州", "周末爱逛独立书店，手上总有一本读到一半的小说。",
     ["读书", "咖啡", "独立电影", "写作"], "慢热、喜欢深度长聊", "可以分享书单和城市角落的朋友", ["真诚", "松弛感"], True),
    ("p02", "山路少年", 29, "male", "成都", "徒步爱好者，最近在计划川西的几条轻装线路。",
     ["徒步", "露营", "摄影", "咖啡"], "真诚、轻松、不端着", "一起出发的户外搭子", ["好奇心", "靠谱守信"], True),
    ("p03", "薄荷气泡", 24, "female", "上海", "白天做设计，夜里听播客。喜欢干净的对话和有品味的饭局。",
     ["设计", "播客", "美食", "展览"], "轻松幽默", "轻松自然、不端着的朋友", ["独立自由", "真诚"], True),
    ("p04", "代码与琴弦", 31, "male", "深圳", "工程师，业余练吉他。相信好的友谊也像好的接口——清晰又温柔。",
     ["编程", "吉他", "音乐", "咖啡"], "直球、坦诚直接", "一起成长的学习伙伴", ["持续成长", "真诚"], True),
    ("p05", "小鹿乱撞", 23, "female", "北京", "跑步治百病，也爱猫。想找人一起晨跑或云吸猫。",
     ["跑步", "猫", "瑜伽", "电影"], "外向活泼", "能互相督促的运动伙伴", ["乐观积极"], True),
    ("p06", "青石巷口", 33, "male", "南京", "历史迷 + 博物馆常客，也下得了厨房。",
     ["历史", "博物馆", "厨艺", "茶"], "安静陪伴型", "可以深度交流的朋友", ["尊重边界"], False),
    ("p07", "云端画板", 26, "female", "广州", "插画师，喜欢收集城市里的小细节，周末常去看展。",
     ["绘画", "展览", "摄影", "花艺"], "慢热、先观察再深入", "可以分享书单和城市角落的朋友", ["温柔包容"], True),
    ("p08", "夜航船长", 28, "male", "厦门", "出海和潜水是我充电的方式，陆地上也爱骑行看海。",
     ["潜水", "骑行", "旅行", "摄影"], "真诚、轻松、不端着", "一起出发的旅伴/户外搭子", ["好奇心"], False),
    ("p09", "软乎乎的风", 25, "female", "杭州", "咖啡店常客，写一点短文，养了一只很黏人的狗。",
     ["咖啡", "写作", "狗", "电影"], "偏爱文字交流", "轻松自然、不端着的朋友", ["温柔包容", "松弛感"], True),
    ("p10", "棋逢对手", 30, "male", "武汉", "桌游和剧本杀重度爱好者，也偶尔去听脱口秀。",
     ["桌游", "剧本杀", "脱口秀", "游戏"], "轻松幽默", "轻松自然、不端着的朋友", ["乐观积极"], True),
    ("p11", "向阳花开", 22, "female", "成都", "大学生，爱看展览和独立电影，想认识同城聊得来的朋友。",
     ["展览", "独立电影", "读书", "美食"], "慢热、喜欢深度长聊", "可以深度交流的朋友", ["真诚"], True),
    ("p12", "节奏练习生", 27, "male", "上海", "白天写代码，晚上练街舞。相信身体和大脑都要保持节奏感。",
     ["街舞", "健身", "音乐", "编程"], "外向活泼", "能互相督促的运动伙伴", ["持续成长"], False),
    ("p13", "一叶知秋", 34, "female", "北京", "编辑，热爱古典音乐和园艺，周末喜欢安静地待在植物旁边。",
     ["古典音乐", "园艺", "读书", "茶"], "安静陪伴型", "可以深度交流的朋友", ["尊重边界", "松弛感"], False),
    ("p14", "热气腾腾", 26, "male", "重庆", "资深干饭人，研究火锅底料是我的人生课题。",
     ["美食", "厨艺", "旅行", "电影"], "轻松幽默", "一起探索美食的饭搭子", ["乐观积极", "真诚"], True),
    ("p15", "星尘收集者", 29, "female", "南京", "天文爱好者 + 科幻读者，偶尔会熬夜看流星。",
     ["天文", "科幻", "摄影", "读书"], "喜欢深度长聊", "可以深度交流的朋友", ["好奇心"], False),
    ("p16", "绿道骑士", 32, "male", "广州", "骑行通勤，周末会长距离拉练。也喜欢听爵士放松。",
     ["骑行", "爵士", "咖啡", "摄影"], "真诚、轻松、不端着", "一起出发的户外搭子", ["靠谱守信"], True),
    ("p17", "纸短情长", 24, "female", "深圳", "手帐和手作爱好者，相信细碎的日子也值得被温柔记录。",
     ["手工", "花艺", "咖啡", "写作"], "偏爱文字交流", "轻松自然、不端着的朋友", ["温柔包容"], True),
    ("p18", "球场旁的树", 28, "male", "杭州", "羽毛球周常局，也爱看话剧。想找固定球友和周末看展搭子。",
     ["羽毛球", "话剧", "电影", "健身"], "直球、坦诚直接", "能互相督促的运动伙伴", ["靠谱守信"], True),
    ("p19", "胡同里的风", 30, "male", "北京", "在胡同附近上班，下班爱去 livehouse，周末研究手冲咖啡。",
     ["音乐", "咖啡", "摄影", "播客"], "轻松幽默", "轻松自然、不端着的朋友", ["独立自由"], True),
    ("p20", "海风与代码", 35, "female", "深圳", "产品经理，周末攀岩，也在认真学做饭。",
     ["攀岩", "厨艺", "播客", "旅行"], "直球、坦诚直接", "一起成长的学习伙伴", ["持续成长", "真诚"], True),
]


def demo_username(key: str) -> str:
    return f"demo_{key}"


async def seed_demo_users(session: AsyncSession, settings: Settings) -> int:
    names = [demo_username(row[0]) for row in DEMO_USERS]
    existing = set((await session.execute(select(User.username).where(User.username.in_(names)))).scalars())
    missing = [row for row in DEMO_USERS if demo_username(row[0]) not in existing]
    if not missing:
        return 0
    # Demo accounts cannot log in; the hash is of a discarded random secret.
    password_hash = await asyncio.to_thread(hash_password, secrets.token_urlsafe(24), settings.bcrypt_rounds)
    for key, nickname, age, gender, city, bio, interests, style, looking_for, values, auto_like in missing:
        profile = Profile(
            nickname=nickname,
            city=city,
            age=age,
            gender=gender,
            bio=bio,
            interests=list(interests),
            tags=list(interests[:3]),
            communication_style=style,
            values=list(values),
            looking_for=looking_for,
            preference_summary=heuristic.summarize(interests, style, looking_for, values, city),
            avatar_url="",
            filter_city="",
            same_city_preferred=True,
            age_min=18,
            age_max=60,
            gender_preference="any",
            onboarding_completed=True,
        )
        profile.embedding = profile_embedding(profile)
        session.add(
            User(
                username=demo_username(key),
                password_hash=password_hash,
                is_demo=True,
                demo_auto_like=auto_like,
                profile=profile,
            )
        )
    await session.commit()
    logger.info("Seeded %d demo users", len(missing))
    return len(missing)


async def add_demo_likes(session: AsyncSession, user_id: int) -> int:
    """Let the friendly demo users pre-like a newly registered user."""
    demo_ids = (
        await session.execute(select(User.id).where(User.is_demo.is_(True), User.demo_auto_like.is_(True)))
    ).scalars().all()
    if not demo_ids:
        return 0
    already = set(
        (await session.execute(select(MatchAction.actor_id).where(MatchAction.target_id == user_id))).scalars()
    )
    created = 0
    for demo_id in demo_ids:
        if demo_id not in already and demo_id != user_id:
            session.add(MatchAction(actor_id=demo_id, target_id=user_id, action="like"))
            created += 1
    return created


async def ensure_demo_like(session: AsyncSession, user_id: int, candidate_ids: list[int]) -> None:
    """Guarantee that the top recommended demo user has already liked `user_id`."""
    if not candidate_ids:
        return
    demo_ids = set(
        (
            await session.execute(select(User.id).where(User.id.in_(candidate_ids), User.is_demo.is_(True)))
        ).scalars()
    )
    top = next((c for c in candidate_ids if c in demo_ids), None)
    if top is None:
        return
    existing = (
        await session.execute(
            select(MatchAction.id).where(MatchAction.actor_id == top, MatchAction.target_id == user_id)
        )
    ).first()
    if existing is None:
        session.add(MatchAction(actor_id=top, target_id=user_id, action="like"))
