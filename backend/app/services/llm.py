"""OpenAI-compatible chat completions client."""

from __future__ import annotations

import json
import logging
import re
from typing import Any

import httpx

from app.config import Settings

logger = logging.getLogger(__name__)


class LLMClient:
    def __init__(self, settings: Settings, transport: httpx.AsyncBaseTransport | None = None):
        self.settings = settings
        self._transport = transport

    @property
    def enabled(self) -> bool:
        return self.settings.llm_enabled

    @property
    def endpoint(self) -> str:
        base = self.settings.llm_base_url.rstrip("/")
        return base if base.endswith("/chat/completions") else f"{base}/chat/completions"

    async def chat(
        self,
        system: str,
        messages: list[dict[str, str]],
        *,
        temperature: float = 0.7,
        max_tokens: int = 600,
    ) -> str | None:
        """Return the completion text, or None when disabled or on any failure."""
        if not self.enabled:
            return None
        payload = {
            "model": self.settings.llm_model,
            "temperature": temperature,
            "max_tokens": max_tokens,
            "messages": [{"role": "system", "content": system}, *messages],
        }
        headers = {"Authorization": f"Bearer {self.settings.llm_api_key}"}
        try:
            async with httpx.AsyncClient(
                timeout=self.settings.llm_timeout_seconds, transport=self._transport
            ) as client:
                response = await client.post(self.endpoint, json=payload, headers=headers)
                response.raise_for_status()
                content = response.json()["choices"][0]["message"]["content"]
        except (httpx.HTTPError, KeyError, IndexError, TypeError, ValueError) as exc:
            logger.warning("LLM request failed, falling back to heuristics: %s", type(exc).__name__)
            return None
        content = (content or "").strip()
        return content or None

    async def chat_json(self, system: str, prompt: str, *, max_tokens: int = 800) -> Any | None:
        text = await self.chat(
            system + "\n只输出合法 JSON，不要输出任何解释或 Markdown。",
            [{"role": "user", "content": prompt}],
            temperature=0.4,
            max_tokens=max_tokens,
        )
        return parse_json(text) if text else None


def parse_json(text: str) -> Any | None:
    cleaned = re.sub(r"^```(?:json)?\s*|\s*```$", "", text.strip(), flags=re.IGNORECASE)
    try:
        return json.loads(cleaned)
    except ValueError:
        pass
    for opener, closer in (("{", "}"), ("[", "]")):
        start, end = cleaned.find(opener), cleaned.rfind(closer)
        if start != -1 and end > start:
            try:
                return json.loads(cleaned[start : end + 1])
            except ValueError:
                continue
    return None
