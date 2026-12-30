"""Profile serialization and updates."""

from __future__ import annotations

import hashlib
import json

from app.db import utcnow
from app.errors import bad_request
from app.models import Profile
from app.schemas import Filters, ProfileOut, ProfileUpdate, PublicProfile
from app.services import heuristic
from app.services.embedding import profile_embedding

PUBLIC_FIELDS = tuple(PublicProfile.model_fields)


def public_profile(profile: Profile) -> PublicProfile:
    return PublicProfile.model_validate(profile)


def profile_out(profile: Profile) -> ProfileOut:
    data = {name: getattr(profile, name) for name in PUBLIC_FIELDS}
    return ProfileOut(
        **data,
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


def apply_profile_update(profile: Profile, update: ProfileUpdate) -> Profile:
    try:
        changes = update.changes()
    except ValueError as exc:
        raise bad_request(str(exc), "invalid_profile") from exc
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
