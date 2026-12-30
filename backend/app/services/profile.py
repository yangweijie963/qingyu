"""Profile serialization and updates."""

from __future__ import annotations

import hashlib
import json

from app.config import Settings, get_settings
from app.db import utcnow
from app.errors import bad_request
from app.models import Profile
from app.schemas import Filters, PhotoOut, ProfileOut, ProfileUpdate, PublicProfile
from app.services import heuristic
from app.services.embedding import profile_embedding
from app.services.moderation import assert_clean_text

PUBLIC_FIELDS = tuple(k for k in PublicProfile.model_fields if k != "photos")


def _photos_out(profile: Profile) -> list[PhotoOut]:
    photos = list(getattr(profile, "photos", None) or [])
    photos.sort(key=lambda p: (p.sort_order, p.id))
    return [
        PhotoOut(id=p.id, url=p.url, sort_order=p.sort_order, created_at=p.created_at)
        for p in photos
    ]


def public_profile(profile: Profile) -> PublicProfile:
    data = PublicProfile.model_validate(profile)
    data.photos = _photos_out(profile)
    return data


def profile_out(profile: Profile) -> ProfileOut:
    data = {name: getattr(profile, name) for name in PUBLIC_FIELDS}
    return ProfileOut(
        **data,
        photos=_photos_out(profile),
        filter_city=profile.filter_city,
        same_city_preferred=profile.same_city_preferred,
        age_min=profile.age_min,
        age_max=profile.age_max,
        gender_preference=profile.gender_preference,
        filters=Filters(
            city=profile.filter_city,
            same_city_preferred=profile.same_city_preferred,
            age_min=profile.age_min,
            age_max=profile.age_max,
            gender_preference=profile.gender_preference,
        ),
        onboarding_completed=profile.onboarding_completed,
        embedding=list(profile.embedding or []),
        updated_at=profile.updated_at,
    )


def refresh_embedding(profile: Profile) -> None:
    profile.embedding = profile_embedding(profile)
    profile.updated_at = utcnow()


def apply_profile_update(
    profile: Profile,
    update: ProfileUpdate,
    settings: Settings | None = None,
) -> Profile:
    try:
        changes = update.changes()
    except ValueError as exc:
        raise bad_request(str(exc), "invalid_profile") from exc
    settings = settings or get_settings()
    if "nickname" in changes:
        changes["nickname"] = assert_clean_text(
            changes["nickname"], settings, field="昵称", code="nickname_blocked"
        )
    if "bio" in changes:
        changes["bio"] = assert_clean_text(changes["bio"], settings, field="个人简介", code="bio_blocked")
    age_min = changes.get("age_min", profile.age_min)
    age_max = changes.get("age_max", profile.age_max)
    if age_min > age_max:
        raise bad_request("最小年龄不能大于最大年龄", "invalid_age_range")
    for key, value in changes.items():
        setattr(profile, key, value)
    persona_keys = {"interests", "communication_style", "looking_for", "values", "city"}
    if persona_keys & changes.keys() and "preference_summary" not in changes:
        profile.preference_summary = heuristic.summarize(
            profile.interests, profile.communication_style, profile.looking_for, profile.values, profile.city
        )
    refresh_embedding(profile)
    return profile


def profile_fingerprint(profile: Profile) -> str:
    payload = {
        name: getattr(profile, name)
        for name in (
            "city", "age", "gender", "bio", "interests", "tags", "communication_style", "values",
            "looking_for", "preference_summary", "filter_city", "same_city_preferred",
            "age_min", "age_max", "gender_preference",
        )
    }
    return hashlib.sha256(json.dumps(payload, ensure_ascii=False, sort_keys=True).encode()).hexdigest()[:32]
