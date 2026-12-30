package com.qingyu.app.data.remote

import com.qingyu.app.domain.model.DemoProfile
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.domain.model.UserPersona
import com.squareup.moshi.Json

data class TokenResponse(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "token_type") val tokenType: String = "bearer",
    @Json(name = "user_id") val userId: String,
    val username: String = ""
)

data class RegisterRequest(
    val username: String,
    val password: String,
    val phone: String? = null,
    val nickname: String? = null
)

data class LoginRequest(
    val username: String? = null,
    val phone: String? = null,
    val password: String
)

data class SmsSendRequest(
    val phone: String
)

data class SmsSendResponse(
    val phone: String = "",
    @Json(name = "expires_in") val expiresIn: Int = 0,
    @Json(name = "resend_after") val resendAfter: Int = 0,
    val provider: String = "console",
    val message: String = "验证码已发送",
    @Json(name = "dev_code") val devCode: String? = null
)

data class SmsLoginRequest(
    val phone: String,
    val code: String
)

data class AccountDeleteResponse(
    val deleted: Boolean = true,
    val message: String = "账号已注销，相关数据已清理"
)

data class UserMeDto(
    val id: String,
    val username: String,
    val phone: String? = null,
    val nickname: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

data class PhotoDto(
    val id: String = "",
    val url: String = "",
    @Json(name = "sort_order") val sortOrder: Int = 0,
    @Json(name = "created_at") val createdAt: Long = 0L
)

data class ProfileDto(
    val nickname: String = "",
    val age: Int = 25,
    val gender: String = "其他",
    val city: String = "",
    val bio: String = "",
    val interests: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    @Json(name = "communication_style") val communicationStyle: String = "",
    @Json(name = "looking_for") val lookingFor: String = "",
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    val photos: List<PhotoDto> = emptyList(),
    @Json(name = "onboarding_completed") val onboardingCompleted: Boolean = false,
    @Json(name = "filter_city") val filterCity: String = "",
    @Json(name = "same_city_preferred") val sameCityPreferred: Boolean = true,
    @Json(name = "age_min") val ageMin: Int = 18,
    @Json(name = "age_max") val ageMax: Int = 45,
    @Json(name = "gender_preference") val genderPreference: String = "不限"
)

data class OnboardingChatRequest(
    val nickname: String,
    val messages: List<ChatTurnDto>,
    val finished: Boolean = false
)

data class ChatTurnDto(
    val role: String,
    val content: String
)

data class OnboardingChatResponse(
    @Json(name = "assistant_message") val assistantMessage: String? = null,
    val persona: ProfileDto? = null,
    val done: Boolean = false
)

data class DailyMatchDto(
    @Json(name = "user_id") val userId: String,
    val nickname: String,
    val age: Int,
    val gender: String,
    val city: String,
    val bio: String = "",
    val interests: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    @Json(name = "communication_style") val communicationStyle: String = "",
    @Json(name = "looking_for") val lookingFor: String = "",
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    val photos: List<PhotoDto> = emptyList(),
    @Json(name = "match_score") val matchScore: Float = 0f,
    @Json(name = "match_reason") val matchReason: String = "",
    val icebreaker: String = ""
)

data class DailyMatchesResponse(
    val items: List<DailyMatchDto> = emptyList(),
    val exhausted: Boolean = false
)

data class MatchActionRequest(
    val action: String
)

data class MatchActionResponse(
    @Json(name = "mutual_match") val mutualMatch: Boolean = false,
    @Json(name = "conversation_id") val conversationId: String? = null,
    val icebreaker: String? = null,
    @Json(name = "match_reason") val matchReason: String? = null,
    val peer: DailyMatchDto? = null
)

data class ConversationDto(
    val id: String,
    @Json(name = "peer_id") val peerId: String,
    @Json(name = "peer_nickname") val peerNickname: String,
    @Json(name = "peer_age") val peerAge: Int = 0,
    @Json(name = "peer_city") val peerCity: String = "",
    @Json(name = "peer_avatar_url") val peerAvatarUrl: String? = null,
    val icebreaker: String = "",
    @Json(name = "match_reason") val matchReason: String = "",
    @Json(name = "created_at") val createdAt: Long = 0L,
    val blocked: Boolean = false,
    val reported: Boolean = false,
    @Json(name = "last_message_preview") val lastMessagePreview: String = "",
    @Json(name = "last_message_at") val lastMessageAt: Long = 0L,
    @Json(name = "unread_count") val unreadCount: Int = 0
)

data class MessageDto(
    val id: String,
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "sender_id") val senderId: String,
    val content: String,
    @Json(name = "message_type") val messageType: String = "text",
    @Json(name = "image_url") val imageUrl: String? = null,
    @Json(name = "created_at") val createdAt: Long = 0L,
    @Json(name = "sender_is_me") val senderIsMe: Boolean = false
)

data class SendMessageRequest(
    val content: String
)

data class MarkReadRequest(
    @Json(name = "message_id") val messageId: Long? = null
)

data class MarkReadResponse(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "last_read_msg_id") val lastReadMsgId: Long = 0,
    @Json(name = "unread_count") val unreadCount: Int = 0
)

data class MessagesResponse(
    val items: List<MessageDto> = emptyList(),
    val icebreaker: String = ""
)

data class SafetyRequest(
    @Json(name = "target_user_id") val targetUserId: Long,
    val reason: String = ""
)

data class WsEnvelope(
    val type: String,
    @Json(name = "conversation_id") val conversationId: String? = null,
    @Json(name = "message_id") val messageId: String? = null,
    val content: String? = null,
    @Json(name = "message_type") val messageType: String? = null,
    @Json(name = "image_url") val imageUrl: String? = null,
    @Json(name = "sender_id") val senderId: String? = null,
    @Json(name = "created_at") val createdAt: Long? = null,
    val ack: Boolean? = null,
    val conversation: ConversationDto? = null
)

fun ProfileDto.toPersona(): UserPersona = UserPersona(
    nickname = nickname,
    age = age,
    gender = Gender.fromLabel(gender),
    city = city,
    interests = interests,
    communicationStyle = communicationStyle,
    lookingFor = lookingFor,
    bio = bio,
    tags = tags,
    avatarUrl = avatarUrl,
    photos = photos.map { it.url }.filter { it.isNotBlank() },
    onboardingCompleted = onboardingCompleted
)

fun ProfileDto.toFilters(): PreferenceFilters = PreferenceFilters(
    city = filterCity,
    sameCityPreferred = sameCityPreferred,
    ageMin = ageMin,
    ageMax = ageMax,
    genderPreference = Gender.fromLabel(genderPreference)
)

fun UserPersona.toProfileDto(filters: PreferenceFilters): ProfileDto = ProfileDto(
    nickname = nickname,
    age = age,
    gender = gender.label,
    city = city,
    bio = bio,
    interests = interests,
    tags = tags,
    communicationStyle = communicationStyle,
    lookingFor = lookingFor,
    avatarUrl = avatarUrl,
    photos = photos.mapIndexed { index, url -> PhotoDto(url = url, sortOrder = index) },
    onboardingCompleted = onboardingCompleted,
    filterCity = filters.city,
    sameCityPreferred = filters.sameCityPreferred,
    ageMin = filters.ageMin,
    ageMax = filters.ageMax,
    genderPreference = filters.genderPreference.label
)

fun DailyMatchDto.toCard(): RecommendationCard {
    val profile = DemoProfile(
        id = userId,
        nickname = nickname,
        age = age,
        gender = Gender.fromLabel(gender),
        city = city,
        bio = bio,
        interests = interests,
        communicationStyle = communicationStyle,
        lookingFor = lookingFor,
        tags = tags,
        avatarUrl = avatarUrl,
        photos = photos.map { it.url }.filter { it.isNotBlank() },
        mutualLikeChance = 0f
    )
    return RecommendationCard(
        profile = profile,
        matchScore = com.qingyu.app.domain.matching.PreferenceMatcher.featuredMatchScore(matchScore),
        matchReason = matchReason,
        icebreaker = icebreaker
    )
}
