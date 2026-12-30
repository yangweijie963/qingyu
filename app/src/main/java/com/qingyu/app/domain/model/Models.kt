package com.qingyu.app.domain.model

enum class Gender(val label: String) {
    MALE("男"),
    FEMALE("女"),
    OTHER("其他"),
    ANY("不限");

    companion object {
        fun fromLabel(label: String): Gender =
            entries.find { it.label == label || it.name.equals(label, true) } ?: ANY
    }
}

data class UserPersona(
    val nickname: String = "",
    val age: Int = 25,
    val gender: Gender = Gender.OTHER,
    val city: String = "",
    val interests: List<String> = emptyList(),
    val communicationStyle: String = "",
    val lookingFor: String = "",
    val bio: String = "",
    val tags: List<String> = emptyList(),
    val avatarUrl: String? = null,
    val photos: List<String> = emptyList(),
    val onboardingCompleted: Boolean = false
)

data class PreferenceFilters(
    val city: String = "",
    val sameCityPreferred: Boolean = true,
    val ageMin: Int = 18,
    val ageMax: Int = 45,
    val genderPreference: Gender = Gender.ANY
)

data class DemoProfile(
    val id: String,
    val nickname: String,
    val age: Int,
    val gender: Gender,
    val city: String,
    val bio: String,
    val interests: List<String>,
    val communicationStyle: String,
    val lookingFor: String,
    val tags: List<String>,
    val avatarUrl: String? = null,
    val photos: List<String> = emptyList(),
    /** Probability this demo user will mutual-like the current user (0..1). */
    val mutualLikeChance: Float = 0.55f
)

data class RecommendationCard(
    val profile: DemoProfile,
    val matchScore: Float,
    val matchReason: String,
    val icebreaker: String
)

data class MatchSession(
    val matchId: String,
    val peerId: String,
    val peerNickname: String,
    val peerAge: Int,
    val peerCity: String,
    val peerAvatarUrl: String? = null,
    val icebreaker: String,
    val matchReason: String,
    val createdAt: Long,
    val blocked: Boolean = false,
    val reported: Boolean = false,
    val lastMessagePreview: String = "",
    val lastMessageAt: Long = 0L,
    val unreadCount: Int = 0
)

data class ChatMessage(
    val id: String,
    val matchId: String,
    val senderIsMe: Boolean,
    val content: String,
    val createdAt: Long,
    val messageType: String = "text",
    val imageUrl: String? = null
)

data class LlmConfig(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini"
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

data class OnboardingTurn(
    val role: String, // "assistant" | "user"
    val content: String
)
