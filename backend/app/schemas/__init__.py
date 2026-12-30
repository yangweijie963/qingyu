"""Pydantic request/response schemas."""

from __future__ import annotations

import re
from datetime import datetime, timezone
from typing import Annotated, Literal

from pydantic import (
    AliasChoices,
    BaseModel,
    BeforeValidator,
    ConfigDict,
    Field,
    field_validator,
    model_validator,
)


def _to_id(value) -> str:
    return str(value)


def _to_millis(value) -> int:
    if isinstance(value, datetime):
        if value.tzinfo is None:
            value = value.replace(tzinfo=timezone.utc)
        return int(value.timestamp() * 1000)
    return int(value)


# Wire format shared with the Android client: string ids and epoch milliseconds.
Id = Annotated[str, BeforeValidator(_to_id)]
Millis = Annotated[int, BeforeValidator(_to_millis)]

GENDER_ALIASES = {
    "male": "male",
    "m": "male",
    "男": "male",
    "男生": "male",
    "female": "female",
    "f": "female",
    "女": "female",
    "女生": "female",
    "other": "other",
    "其他": "other",
    "any": "any",
    "不限": "any",
    "": "any",
}
PHONE_RE = re.compile(r"^\+?\d{6,15}$")
USERNAME_RE = re.compile(r"^[^\s\x00-\x1f]{1,32}$")


def normalize_gender(value: str | None, *, allow_any: bool) -> str:
    key = (value or "").strip().lower()
    gender = GENDER_ALIASES.get(key)
    if gender is None or (gender == "any" and not allow_any):
        raise ValueError("性别取值无效")
    return gender


def clean_tags(value) -> list[str]:
    if value is None:
        return []
    if isinstance(value, str):
        value = re.split(r"[,，、;；\n]", value)
    result: list[str] = []
    for item in value:
        tag = str(item).strip()[:24]
        if tag and tag not in result:
            result.append(tag)
    return result[:20]


class ORMModel(BaseModel):
    model_config = ConfigDict(from_attributes=True)


# ---------- Auth ----------


class RegisterRequest(BaseModel):
    username: str | None = None
    phone: str | None = None
    account: str | None = Field(default=None, description="手机号或用户名，自动识别")
    password: str = Field(min_length=6, max_length=64)
    nickname: str | None = None

    @model_validator(mode="after")
    def _check_identity(self) -> "RegisterRequest":
        if self.nickname is not None:
            self.nickname = self.nickname.strip()[:32] or None
        if self.account and not (self.username or self.phone):
            account = self.account.strip()
            if PHONE_RE.match(account):
                self.phone = account
            else:
                self.username = account
        self.username = (self.username or "").strip() or None
        self.phone = (self.phone or "").strip().replace(" ", "") or None
        if not self.username and not self.phone:
            raise ValueError("请填写手机号或用户名")
        if self.phone and not PHONE_RE.match(self.phone):
            raise ValueError("手机号格式不正确")
        if self.username and not USERNAME_RE.match(self.username):
            raise ValueError("用户名需为 1-32 位且不能包含空格")
        if self.username and self.username.lower().startswith("demo_"):
            raise ValueError("该用户名不可用")
        if len(self.password.encode("utf-8")) > 72:
            raise ValueError("密码过长")
        return self


class LoginRequest(BaseModel):
    username: str | None = None
    phone: str | None = None
    account: str | None = None
    password: str = Field(min_length=1, max_length=128)

    @property
    def identifiers(self) -> list[str]:
        return [v.strip() for v in (self.account, self.username, self.phone) if v and v.strip()]

    @property
    def identifier(self) -> str:
        return self.identifiers[0] if self.identifiers else ""

    @model_validator(mode="after")
    def _check_identifier(self) -> "LoginRequest":
        if not self.identifier:
            raise ValueError("请填写手机号或用户名")
        return self


class SmsSendRequest(BaseModel):
    phone: str

    @model_validator(mode="after")
    def _check_phone(self) -> "SmsSendRequest":
        self.phone = (self.phone or "").strip().replace(" ", "")
        if not PHONE_RE.match(self.phone):
            raise ValueError("手机号格式不正确")
        return self


class SmsSendResponse(BaseModel):
    phone: str
    expires_in: int
    resend_after: int
    provider: str = "console"
    message: str = "验证码已发送"
    # Only populated in local/dev for easier client联调.
    dev_code: str | None = None


class SmsLoginRequest(BaseModel):
    phone: str
    code: str = Field(min_length=4, max_length=8)

    @model_validator(mode="after")
    def _check(self) -> "SmsLoginRequest":
        self.phone = (self.phone or "").strip().replace(" ", "")
        self.code = (self.code or "").strip()
        if not PHONE_RE.match(self.phone):
            raise ValueError("手机号格式不正确")
        if not self.code.isdigit():
            raise ValueError("验证码格式不正确")
        return self


class UserOut(ORMModel):
    id: Id
    username: str = ""
    phone: str | None = None
    nickname: str = ""
    avatar_url: str | None = None
    onboarding_completed: bool = False
    created_at: Millis


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: int
    user_id: Id
    username: str = ""
    user: UserOut


class AccountDeleteResponse(BaseModel):
    deleted: bool = True
    message: str = "账号已注销，相关数据已清理"


# ---------- Profile ----------


class Filters(BaseModel):
    city: str = ""
    same_city_preferred: bool = True
    age_min: int = 18
    age_max: int = 45
    gender_preference: str = "any"


def _empty_avatar_to_none(value):
    if value is None:
        return None
    text = str(value).strip()
    return text or None


AvatarUrl = Annotated[str | None, BeforeValidator(_empty_avatar_to_none)]


class PhotoOut(ORMModel):
    id: Id
    url: str
    sort_order: int = 0
    created_at: Millis = 0


class PublicProfile(ORMModel):
    user_id: Id
    nickname: str
    city: str
    age: int
    gender: str
    bio: str
    interests: list[str]
    tags: list[str]
    communication_style: str
    values: list[str]
    looking_for: str
    preference_summary: str
    avatar_url: AvatarUrl = None
    photos: list[PhotoOut] = Field(default_factory=list)


class ProfileOut(PublicProfile):
    filter_city: str
    same_city_preferred: bool
    age_min: int
    age_max: int
    gender_preference: str
    filters: Filters
    onboarding_completed: bool
    embedding: list[float] = Field(default_factory=list)
    updated_at: Millis


class FiltersUpdate(BaseModel):
    city: str | None = None
    same_city_preferred: bool | None = None
    age_min: int | None = Field(default=None, ge=18, le=80)
    age_max: int | None = Field(default=None, ge=18, le=80)
    gender_preference: str | None = None


TEXT_LIMITS = {
    "nickname": 32, "city": 32, "bio": 500, "communication_style": 200, "looking_for": 200,
    "preference_summary": 500, "avatar_url": 500, "filter_city": 32,
}


class ProfileUpdate(BaseModel):
    """Partial update: omitted fields keep their current values."""

    nickname: str | None = None
    city: str | None = None
    age: int | None = Field(default=None, ge=18, le=80)
    gender: str | None = None
    bio: str | None = None
    interests: list[str] | str | None = None
    tags: list[str] | str | None = None
    communication_style: str | None = None
    values: list[str] | str | None = None
    looking_for: str | None = None
    preference_summary: str | None = None
    avatar_url: str | None = None
    onboarding_completed: bool | None = None

    filter_city: str | None = None
    same_city_preferred: bool | None = None
    age_min: int | None = Field(default=None, ge=18, le=80)
    age_max: int | None = Field(default=None, ge=18, le=80)
    gender_preference: str | None = None
    filters: FiltersUpdate | None = None

    @field_validator("gender")
    @classmethod
    def _gender(cls, value):
        if value is None:
            return None
        gender = normalize_gender(value, allow_any=True)
        return "other" if gender == "any" else gender

    @field_validator("interests", "tags", "values")
    @classmethod
    def _tags(cls, value):
        return None if value is None else clean_tags(value)

    def changes(self) -> dict:
        data = self.model_dump(exclude_none=True, exclude={"filters"})
        if self.filters is not None:
            nested = self.filters.model_dump(exclude_none=True)
            if "city" in nested:
                nested["filter_city"] = nested.pop("city")
            data.update(nested)
        if "gender_preference" in data:
            data["gender_preference"] = normalize_gender(data["gender_preference"], allow_any=True)
        for key, limit in TEXT_LIMITS.items():
            if key in data:
                data[key] = data[key].strip()[:limit]
        if data.get("nickname") == "":
            data.pop("nickname")
        return data


# ---------- Onboarding ----------


class OnboardingTurn(BaseModel):
    role: Literal["assistant", "user"]
    content: str

    @field_validator("content")
    @classmethod
    def _clip(cls, value: str) -> str:
        return value.strip()[:1000]


class OnboardingRequest(BaseModel):
    message: str = Field(default="", max_length=1000, validation_alias=AliasChoices("message", "content"))
    messages: list[OnboardingTurn] | None = Field(
        default=None, max_length=40, description="客户端持有的完整对话记录"
    )
    nickname: str | None = None
    reset: bool = False
    finish: bool = Field(default=False, validation_alias=AliasChoices("finish", "finished"))


class OnboardingResponse(BaseModel):
    reply: str
    assistant_message: str
    turn: int
    total_turns: int
    min_turns: int = 3
    max_turns: int = 5
    completed: bool
    done: bool
    can_finish: bool
    source: Literal["llm", "heuristic"]
    turns: list[OnboardingTurn]
    persona: ProfileOut | None = None
    embedding: list[float] | None = None


# ---------- Matches ----------


class MatchCard(PublicProfile):
    target_user_id: Id
    match_score: float
    similarity: float
    shared_interests: list[str]
    match_reason: str
    icebreaker: str


class DailyMatchesResponse(BaseModel):
    date: str
    batch: int
    cached: bool
    exhausted: bool
    items: list[MatchCard]


class MatchActionRequest(BaseModel):
    action: Literal["like", "skip"]

    @field_validator("action", mode="before")
    @classmethod
    def _lower(cls, value):
        return value.strip().lower() if isinstance(value, str) else value


# ---------- Chat ----------


class MessageCreate(BaseModel):
    content: str = Field(min_length=1, max_length=2000)
    client_msg_id: str | None = Field(default=None, max_length=64)

    @field_validator("content")
    @classmethod
    def _strip(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("消息内容不能为空")
        return value


class MessageOut(ORMModel):
    id: Id
    conversation_id: Id
    sender_id: Id
    content: str = ""
    message_type: Literal["text", "image"] = "text"
    image_url: AvatarUrl = None
    client_msg_id: str | None = None
    created_at: Millis
    sender_is_me: bool = False


class MessageList(BaseModel):
    conversation_id: Id
    icebreaker: str = ""
    items: list[MessageOut]
    has_more: bool


class ConversationOut(BaseModel):
    id: Id
    peer_id: Id
    peer_nickname: str
    peer_age: int
    peer_city: str
    peer_avatar_url: AvatarUrl = None
    peer: PublicProfile
    icebreaker: str
    match_reason: str
    created_at: Millis
    last_message_at: Millis
    last_message_preview: str
    last_message: MessageOut | None = None
    unread_count: int = 0
    blocked: bool = False
    reported: bool = False


class MarkReadRequest(BaseModel):
    message_id: int | None = Field(default=None, ge=1, description="已读到的消息 ID；省略则标记为最新消息")


class MarkReadResponse(BaseModel):
    conversation_id: Id
    last_read_msg_id: int
    unread_count: int = 0
    message: str = "已标记为已读"


class MatchActionResponse(BaseModel):
    target_user_id: Id
    action: Literal["like", "skip"]
    mutual_match: bool
    conversation_id: Id | None = None
    icebreaker: str | None = None
    match_reason: str | None = None
    peer: PublicProfile | None = None
    conversation: ConversationOut | None = None
    message: str


# ---------- Safety ----------


class BlockRequest(BaseModel):
    target_user_id: int = Field(validation_alias=AliasChoices("target_user_id", "user_id", "blocked_user_id"))
    reason: str = Field(default="", max_length=200)


class BlockResponse(BaseModel):
    target_user_id: Id
    blocked: bool = True
    message: str


class ReportRequest(BaseModel):
    target_user_id: int = Field(validation_alias=AliasChoices("target_user_id", "user_id", "reported_user_id"))
    reason: str = Field(default="用户举报", max_length=100)
    detail: str = Field(default="", max_length=1000)
    conversation_id: int | None = None
    block: bool = True


class ReportResponse(BaseModel):
    id: Id
    target_user_id: Id
    reason: str
    status: str
    blocked: bool
    message: str
    created_at: Millis
