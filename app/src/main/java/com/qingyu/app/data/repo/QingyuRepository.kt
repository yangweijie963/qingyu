package com.qingyu.app.data.repo

import com.qingyu.app.domain.matching.SwipeResult
import com.qingyu.app.domain.model.AuthCredentials
import com.qingyu.app.domain.model.ChatMessage
import com.qingyu.app.domain.model.LlmConfig
import com.qingyu.app.domain.model.MatchSession
import com.qingyu.app.domain.model.OnboardingTurn
import com.qingyu.app.domain.model.OnlineSettings
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.domain.model.UserPersona
import kotlinx.coroutines.flow.Flow

/**
 * Unified data contract for offline demo and online FastAPI backends.
 */
interface QingyuRepository {
    val personaFlow: Flow<UserPersona>
    val filtersFlow: Flow<PreferenceFilters>
    val llmConfigFlow: Flow<LlmConfig>
    val onlineSettingsFlow: Flow<OnlineSettings>
    val matchesFlow: Flow<List<MatchSession>>
    val notificationsEnabledFlow: Flow<Boolean>

    fun observeMatch(matchId: String): Flow<MatchSession?>
    fun observeMessages(matchId: String): Flow<List<ChatMessage>>

    suspend fun saveNickname(nickname: String)
    suspend fun savePersona(persona: UserPersona)
    suspend fun saveFilters(filters: PreferenceFilters)
    suspend fun saveLlmConfig(config: LlmConfig)
    suspend fun saveOnlineSettings(settings: OnlineSettings)
    suspend fun setNotificationsEnabled(enabled: Boolean)

    /** Persist avatar locally and/or upload online. Returns displayable avatar URL/path. */
    suspend fun updateAvatar(imageBytes: ByteArray, mimeType: String): String

    /** Mark a conversation as read (clears unread badge). */
    suspend fun markConversationRead(matchId: String)

    suspend fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>): UserPersona
    suspend fun resetOnboardingForRefresh()

    /** Next onboarding assistant reply (LLM if configured, else local engine). */
    suspend fun nextOnboardingAssistantReply(
        nickname: String,
        turns: List<OnboardingTurn>,
        questionIndex: Int
    ): String

    /**
     * @param forceRefresh rebuild today's batch when true (manual refresh).
     * @return empty list when today's batch is exhausted (do not invent infinite batches).
     */
    suspend fun getDailyRecommendations(forceRefresh: Boolean = false): List<RecommendationCard>

    /** Manual refresh preferring candidates not yet shown today. */
    suspend fun refreshDailyBatch(): List<RecommendationCard>

    suspend fun swipe(card: RecommendationCard, like: Boolean): SwipeResult

    suspend fun sendMessage(matchId: String, text: String): ChatMessage
    suspend fun blockMatch(matchId: String)
    suspend fun reportMatch(matchId: String)

    /** Online auth — no-ops / errors in local mode implementations as documented. */
    suspend fun register(credentials: AuthCredentials): Result<OnlineSettings>
    suspend fun login(credentials: AuthCredentials): Result<OnlineSettings>
    suspend fun logout()
    suspend fun syncProfileFromRemote(): Result<UserPersona>

    /** Connect / disconnect realtime channel (online only). */
    fun ensureRealtimeConnected()
    fun disconnectRealtime()

    suspend fun resetSwipesForDemo()

    /** Absolute or resolvable media base (online backend URL, or empty for local). */
    suspend fun mediaBaseUrl(): String
}
