"""Offline Chinese heuristics for onboarding, match copy and demo replies."""

from __future__ import annotations

import re
from collections.abc import Iterable

INTEREST_CATALOG = [
    "徒步", "摄影", "咖啡", "读书", "电影", "音乐", "吉他", "钢琴", "跑步", "健身",
    "美食", "厨艺", "烘焙", "旅行", "露营", "猫", "狗", "桌游", "游戏", "编程",
    "设计", "写作", "播客", "展览", "博物馆", "骑行", "瑜伽", "滑雪", "潜水", "绘画",
    "手工", "花艺", "茶", "羽毛球", "篮球", "网球", "足球", "游泳", "剧本杀", "脱口秀",
    "话剧", "独立电影", "爵士", "古典音乐", "街舞", "滑板", "冲浪", "志愿者", "公益",
    "园艺", "天文", "科幻", "历史", "动漫", "攀岩", "爬山", "演唱会", "探店",
]

INTEREST_SYNONYMS = {
    "看书": "读书", "阅读": "读书", "小说": "读书", "书": "读书",
    "做饭": "厨艺", "下厨": "厨艺", "美食探店": "探店", "吃": "美食",
    "拍照": "摄影", "相机": "摄影",
    "写代码": "编程", "代码": "编程", "程序员": "编程",
    "爬山": "徒步", "登山": "徒步",
    "旅游": "旅行", "出游": "旅行",
    "听歌": "音乐", "唱歌": "音乐",
    "看电影": "电影", "观影": "电影",
    "看展": "展览", "画展": "展览",
    "画画": "绘画", "插画": "绘画",
    "猫咪": "猫", "撸猫": "猫", "狗狗": "狗", "遛狗": "狗",
    "慢跑": "跑步", "晨跑": "跑步", "夜跑": "跑步",
    "喝茶": "茶", "品茶": "茶",
    "打球": "羽毛球",
    "打游戏": "游戏",
    "手冲": "咖啡",
}

CITIES = [
    "北京", "上海", "广州", "深圳", "杭州", "成都", "重庆", "武汉", "西安", "南京",
    "苏州", "天津", "长沙", "郑州", "青岛", "厦门", "福州", "宁波", "无锡", "合肥",
    "济南", "大连", "沈阳", "昆明", "贵阳", "南宁", "海口", "三亚", "兰州", "乌鲁木齐",
    "呼和浩特", "哈尔滨", "长春", "石家庄", "太原", "珠海", "东莞", "佛山", "南昌",
]

STYLES = [
    ("慢热", "慢热、先观察再深入"),
    ("直球", "直球、坦诚直接"),
    ("坦诚", "直球、坦诚直接"),
    ("直接", "直球、坦诚直接"),
    ("幽默", "轻松幽默"),
    ("搞笑", "轻松幽默"),
    ("深度", "喜欢深度长聊"),
    ("深入", "喜欢深度长聊"),
    ("文字", "偏爱文字交流"),
    ("打字", "偏爱文字交流"),
    ("语音", "喜欢语音聊天"),
    ("安静", "安静陪伴型"),
    ("内向", "慢热、先观察再深入"),
    ("外向", "外向活泼"),
    ("活泼", "外向活泼"),
    ("开朗", "外向活泼"),
    ("轻松", "真诚、轻松、不端着"),
]

LOOKING_FOR = [
    (("饭搭子", "干饭", "一起吃饭", "探店"), "一起探索美食的饭搭子"),
    (("运动", "健身搭子", "球友", "跑友"), "能互相督促的运动伙伴"),
    (("户外", "旅伴", "旅行", "徒步", "露营"), "一起出发的旅伴/户外搭子"),
    (("学习", "成长", "进步"), "一起成长的学习伙伴"),
    (("书友", "书单", "读书"), "可以分享书单和城市角落的朋友"),
    (("深度", "灵魂", "走心", "深入"), "可以深度交流的朋友"),
    (("轻松", "不端着", "自在"), "轻松自然、不端着的朋友"),
]

VALUES = [
    (("真诚", "真实", "坦诚"), "真诚"),
    (("尊重", "边界"), "尊重边界"),
    (("自由", "独立"), "独立自由"),
    (("成长", "上进", "学习"), "持续成长"),
    (("松弛", "放松", "慢生活", "不内卷"), "松弛感"),
    (("靠谱", "守信", "责任"), "靠谱守信"),
    (("好奇", "新鲜", "探索"), "好奇心"),
    (("温柔", "善良", "包容"), "温柔包容"),
    (("乐观", "积极", "阳光"), "乐观积极"),
]

ONBOARDING_QUESTIONS = [
    "你好呀～我是轻遇的小助手。最近你在忙什么、迷上了什么？随便聊聊就好。",
    "和人聊天时，你更喜欢慢热深入，还是轻松幽默、直球坦诚？",
    "你更想遇见什么样的朋友呢？比如饭搭子、运动伙伴，或是可以深度交流的人。",
    "你现在主要在哪个城市活动？方便的话也告诉我你的年龄和性别，我好帮你找到更合适的人～",
    "还有什么想补充的吗？比如你特别看重的品质，或相处的节奏～说完我帮你整理成「同频名片」。",
]


def extract_interests(text: str) -> list[str]:
    found: list[str] = []
    for item in INTEREST_CATALOG:
        if item in text:
            found.append(item)
    for word, canonical in INTEREST_SYNONYMS.items():
        if word in text and canonical not in found:
            if word == "书" and not re.search(r"看.{0,2}书|读.{0,2}书|书店|书单", text):
                continue
            if word == "吃" and not re.search(r"好吃|吃货|爱吃|喜欢吃", text):
                continue
            found.append(canonical)
    if "独立电影" in found and "电影" in found:
        found.remove("电影")
    if "古典音乐" in found and "音乐" in found:
        found.remove("音乐")
    if "爬山" in found and "徒步" in found:
        found.remove("爬山")
    if found:
        return found[:6]
    extras: list[str] = []
    for pattern in (r"喜欢(.{2,8}?)(?:[，。、！\s]|$)", r"最近在(.{2,10}?)(?:[，。、！\s]|$)", r"迷上了?(.{2,8}?)(?:[，。、！\s]|$)"):
        for match in re.finditer(pattern, text):
            token = match.group(1).strip()
            if token and token not in extras:
                extras.append(token)
    return extras[:5]


def extract_city(text: str) -> str | None:
    hits = [(text.find(c), c) for c in CITIES if c in text]
    return min(hits)[1] if hits else None


def extract_age(text: str) -> int | None:
    match = re.search(r"(\d{2})\s*岁", text) or re.search(r"(?:年龄|今年)\s*[:：是]?\s*(\d{2})", text)
    if match:
        age = int(match.group(1))
        if 18 <= age <= 80:
            return age
    return None


def extract_gender(text: str) -> str | None:
    patterns = [
        (r"(?:我是|本人|我|性别[:：]?)\s*(?:一个|个)?\s*(?:女|女生|女孩|女性)", "female"),
        (r"(?:我是|本人|我|性别[:：]?)\s*(?:一个|个)?\s*(?:男|男生|男孩|男性)", "male"),
        (r"\d{2}\s*岁?[，,\s]*的?(女)", "female"),
        (r"\d{2}\s*岁?[，,\s]*的?(男)", "male"),
        (r"(女)(?:生|性)?[，,\s]*\d{2}\s*岁", "female"),
        (r"(男)(?:生|性)?[，,\s]*\d{2}\s*岁", "male"),
        (r"(?:^|[，,\s])(女)(?:生|性)?(?:$|[，,。\s])", "female"),
        (r"(?:^|[，,\s])(男)(?:生|性)?(?:$|[，,。\s])", "male"),
    ]
    for pattern, gender in patterns:
        if re.search(pattern, text):
            return gender
    return None


def extract_style(text: str) -> str:
    for key, style in STYLES:
        if key in text:
            return style
    return ""


def extract_looking_for(text: str) -> str:
    for keys, value in LOOKING_FOR:
        if any(k in text for k in keys):
            return value
    return ""


def extract_values(text: str) -> list[str]:
    return [value for keys, value in VALUES if any(k in text for k in keys)][:4]


def extract_gender_preference(text: str) -> str | None:
    if re.search(r"(?:想认识|想找|希望认识|找|认识)(?:一些|几个|个)?女", text):
        return "female"
    if re.search(r"(?:想认识|想找|希望认识|找|认识)(?:一些|几个|个)?男", text):
        return "male"
    return None


def summarize(interests: list[str], style: str, looking_for: str, values: list[str], city: str) -> str:
    parts = []
    if city:
        parts.append(f"坐标{city}")
    if interests:
        parts.append(f"喜欢{'、'.join(interests[:3])}")
    if style:
        parts.append(f"沟通{style}")
    if values:
        parts.append(f"看重{'、'.join(values[:2])}")
    if looking_for:
        parts.append(f"期待{looking_for}")
    return "，".join(parts) + "。" if parts else "愿意慢慢认识新朋友。"


def extract_persona(answers: list[str], existing: dict) -> dict:
    blob = "\n".join(answers)

    def at(i: int) -> str:
        return answers[i] if i < len(answers) else ""

    interests = extract_interests(at(0)) or extract_interests(blob) or list(existing.get("interests") or [])
    for extra in extract_interests(blob):
        if extra not in interests and len(interests) < 6 and extra in INTEREST_CATALOG:
            interests.append(extra)
    style = extract_style(at(1)) or extract_style(blob) or existing.get("communication_style") or "真诚、轻松、不端着"
    looking_for = (
        extract_looking_for(at(2))
        or (at(2).strip()[:60] if at(2).strip() else "")
        or extract_looking_for(blob)
        or existing.get("looking_for")
        or "聊得来、节奏合拍的朋友"
    )
    values = extract_values(blob) or list(existing.get("values") or []) or ["真诚"]
    city = extract_city(at(3)) or extract_city(blob) or existing.get("city") or ""
    age = extract_age(blob) or existing.get("age") or 25
    gender = extract_gender(at(3)) or extract_gender(blob) or existing.get("gender") or "other"

    bio_parts = []
    if interests:
        bio_parts.append(f"最近在关注：{'、'.join(interests[:4])}。")
    bio_parts.append(f"沟通偏好：{style}。")
    bio_parts.append(f"希望遇见：{looking_for}。")
    tags = list(dict.fromkeys([*interests[:5], *values[:2], style.split("、")[0][:8]]))

    persona = {
        "interests": interests,
        "communication_style": style,
        "looking_for": looking_for,
        "values": values,
        "city": city,
        "age": age,
        "gender": gender,
        "bio": " ".join(bio_parts),
        "tags": tags[:8],
        "preference_summary": summarize(interests, style, looking_for, values, city),
    }
    pref = extract_gender_preference(blob)
    if pref:
        persona["gender_preference"] = pref
    if re.search(r"不限城市|异地也可以|不介意异地|线上也行", blob):
        persona["same_city_preferred"] = False
    return persona


def next_question(index: int, last_answer: str = "") -> str:
    question = ONBOARDING_QUESTIONS[min(index, len(ONBOARDING_QUESTIONS) - 1)]
    if not last_answer:
        return question
    ack = "收到～"
    if index == 1:
        interests = extract_interests(last_answer)
        if interests:
            ack = f"「{interests[0]}」听起来很棒！"
    elif index == 2:
        style = extract_style(last_answer)
        if style:
            ack = f"明白，你的聊天方式偏「{style}」。"
    elif index == 3:
        ack = "记下啦。"
    elif index == 4:
        city = extract_city(last_answer)
        if city:
            ack = f"{city}是个好地方～"
    return f"{ack}{question}"


def shared_interests(a: Iterable[str], b: Iterable[str]) -> list[str]:
    b_set = {t.strip() for t in b}
    return [t for t in dict.fromkeys(x.strip() for x in a) if t and t in b_set]


def match_reason(me, peer, score: float) -> str:
    shared = shared_interests([*me.interests, *me.tags], [*peer.interests, *peer.tags])[:3]
    preferred_city = me.filter_city or me.city
    parts: list[str] = []
    if shared:
        parts.append(f"你们都对「{'、'.join(shared)}」感兴趣")
    elif peer.interests:
        parts.append(f"ta 最近在聊「{'、'.join(peer.interests[:2])}」，和你的节奏很搭")
    if preferred_city and peer.city == preferred_city:
        parts.append(f"同在{peer.city}，见面聊天更方便")
    common_values = shared_interests(me.values or [], peer.values or [])
    if common_values:
        parts.append(f"你们都看重「{common_values[0]}」")
    if peer.communication_style:
        parts.append(f"ta 的交流方式：{peer.communication_style[:18]}")
    if not parts:
        parts.append(f"综合兴趣与偏好，你们的同频指数约 {int(score)}%")
    return "；".join(parts[:2]) + "。"


def icebreaker(me, peer) -> str:
    shared = shared_interests([*me.interests, *me.tags], [*peer.interests, *peer.tags])
    if shared:
        return f"最近关于「{shared[0]}」有没有什么新发现？想听听你的看法～"
    if peer.interests:
        return f"看到你喜欢「{peer.interests[0]}」，最近有在实践吗？"
    if peer.city:
        return f"在{peer.city}有没有常去的宝藏角落想分享？"
    return "嗨，今天过得怎么样？随便聊聊最近在忙什么～"


def demo_reply(peer, icebreaker_text: str, user_message: str, count: int) -> str:
    interests = list(peer.interests or []) or ["生活里的小事"]
    hit = next((i for i in interests if i in user_message), None)
    if count <= 1 and icebreaker_text and icebreaker_text[:6] in user_message:
        return f"哈哈刚好想从这个话题开始～我对「{interests[0]}」也挺有感觉的，你是怎么入坑的？"
    if hit:
        return f"说到「{hit}」，我最近也在琢磨这个。你那边有什么推荐吗？"
    if any(w in user_message for w in ("在吗", "你好", "嗨", "哈喽")):
        return "在的在的～刚看到你的消息。今天过得怎么样？"
    if "?" in user_message or "？" in user_message:
        return f"好问题。我比较{peer.communication_style or '随性'}，也喜欢和同频的人慢慢熟悉。你呢，你怎么看？"
    if len(user_message) < 6:
        return "收到～多跟我说说也没关系，我不着急。"
    options = [
        f"听起来很有意思。我对「{interests[1] if len(interests) > 1 else interests[0]}」也有共鸣。",
        "嗯嗯，我觉得我们聊天的感觉挺自然的。你平时周末一般怎么安排？",
        f"谢谢分享～{peer.city or '我'}这边最近也挺适合出去走走的，有空可以继续聊。",
        f"这句话戳到我了。我比较{peer.communication_style or '直接'}，希望没有聊太快～",
    ]
    return options[count % len(options)]
