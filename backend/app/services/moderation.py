"""Lightweight Chinese content safety / sensitive-word filter (V4)."""

from __future__ import annotations

import logging
import re
from functools import lru_cache
from pathlib import Path

from app.config import Settings
from app.errors import bad_request

logger = logging.getLogger(__name__)

# Built-in lightweight denylist — obvious scam / adult / abuse phrases.
# Extend via SENSITIVE_WORDS (comma/newline) or SENSITIVE_WORDS_FILE.
DEFAULT_WORDS = (
    "加微信",
    "加我微信",
    "加VX",
    "加vx",
    "加V信",
    "加QQ",
    "私聊赚钱",
    "日赚",
    "稳赚不赔",
    "博彩",
    "色情",
    "约炮",
    "一夜情",
    "裸聊",
    "援交",
    "色情服务",
    "操你",
    "草你",
    "傻逼",
    "去死",
    "贱人",
    "婊子",
    "妈的",
)


def _split_words(raw: str) -> list[str]:
    parts = re.split(r"[,，\n\r\t;；|]+", raw or "")
    return [p.strip() for p in parts if p.strip()]


@lru_cache(maxsize=8)
def _load_file_words(path: str) -> tuple[str, ...]:
    file_path = Path(path)
    if not path or not file_path.is_file():
        return ()
    try:
        text = file_path.read_text(encoding="utf-8")
    except OSError:
        logger.warning("Unable to read sensitive words file: %s", path)
        return ()
    return tuple(_split_words(text))


def sensitive_word_list(settings: Settings) -> list[str]:
    words = list(DEFAULT_WORDS)
    words.extend(_split_words(settings.sensitive_words))
    words.extend(_load_file_words(settings.sensitive_words_file or ""))
    # Deduplicate while preserving order; drop empty / too-short tokens.
    seen: set[str] = set()
    result: list[str] = []
    for word in words:
        key = word.casefold()
        if len(word) < 2 or key in seen:
            continue
        seen.add(key)
        result.append(word)
    return result


def find_sensitive_hit(text: str, settings: Settings) -> str | None:
    if not text:
        return None
    haystack = text.casefold()
    for word in sensitive_word_list(settings):
        if word.casefold() in haystack:
            return word
    return None


def assert_clean_text(
    text: str,
    settings: Settings,
    *,
    field: str = "内容",
    code: str = "content_blocked",
) -> str:
    """Raise a friendly Chinese error when text hits the denylist."""
    value = (text or "").strip()
    hit = find_sensitive_hit(value, settings)
    if hit is not None:
        raise bad_request(
            f"{field}包含不当或敏感内容，请修改后再试",
            code,
        )
    return value
