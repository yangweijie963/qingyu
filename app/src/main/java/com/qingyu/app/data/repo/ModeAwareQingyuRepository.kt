package com.qingyu.app.data.repo

import com.qingyu.app.domain.matching.SwipeResult
import com.qingyu.app.domain.model.AppMode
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
import kotlinx.coroutines.flow.first

/**
 * Routes calls to local demo or remote FastAPI implementation based on persisted mode.
 */
class ModeAwareQingyuRepository(
    private val local: LocalQingyuRepository,
    private val remote: RemoteQingyuRepository
) : QingyuRepository {

    override val personaFlow: Flow<UserPersona> = local.personaFlow
    override val filtersFlow: Flow<PreferenceFilters> = local.filtersFlow
    override val llmConfigFlow: Flow<LlmConfig> = local.llmConfigFlow
    override val onlineSettingsFlow: Flow<OnlineSettings> = local.onlineSettingsFlow
    override val matchesFlow: Flow<List<MatchSession>> = local.matchesFlow
    override val notificationsEnabledFlow: Flow<Boolean> = local.notificationsEnabledFlow
    override val consentAcceptedFlow: Flow<Boolean> = local.consentAcceptedFlow

    private suspend fun active(): QingyuRepository {
        val settings = onlineSettingsFlow.first()
        return if (settings.canUseOnline) remote else local
    }

    override fun observeMatch(matchId: String): Flow<MatchSession?> = local.observeMatch(matchId)
    override fun observeMessages(matchId: String): Flow<List<ChatMessage>> = local.observeMessages(matchId)

    override suspend fun saveNickname(nickname: String) = active().saveNickname(nickname)
    override suspend fun savePersona(persona: UserPersona) = active().savePersona(persona)
    override suspend fun saveFilters(filters: PreferenceFilters) = active().saveFilters(filters)
    override suspend fun saveLlmConfig(config: LlmConfig) = local.saveLlmConfig(config)
    override suspend fun setNotificationsEnabled(enabled: Boolean) = local.setNotificationsEnabled(enabled)
    override suspend fun setConsentAccepted(accepted: Boolean) = local.setConsentAccepted(accepted)
    override suspend fun updateAvatar(imageBytes: ByteArray, mimeType: String): String =
        active().updateAvatar(imageBytes, mimeType)
    override suspend fun addPhoto(bytes: ByteArray, mimeType: String): List<String> =
        active().addPhoto(bytes, mimeType)
    override suspend fun removePhoto(photoIdOrUrl: String): List<String> =
        active().removePhoto(photoIdOrUrl)
    override suspend fun markConversationRead(matchId: String) = active().markConversationRead(matchId)
    override suspend fun mediaBaseUrl(): String = active().mediaBaseUrl()

    override suspend fun saveOnlineSettings(settings: OnlineSettings) {
        local.saveOnlineSettings(settings)
        remote.saveOnlineSettings(settings)
        if (settings.mode == AppMode.ONLINE && settings.isLoggedIn) {
            remote.ensureRealtimeConnected()
        } else {
            remote.disconnectRealtime()
        }
    }

    override suspend fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>): UserPersona =
        active().completeOnboarding(nickname, turns)

    override suspend fun resetOnboardingForRefresh() = active().resetOnboardingForRefresh()

    override suspend fun nextOnboardingAssistantReply(
        nickname: String,
        turns: List<OnboardingTurn>,
        questionIndex: Int
    ): String = active().nextOnboardingAssistantReply(nickname, turns, questionIndex)

    override suspend fun getDailyRecommendations(forceRefresh: Boolean): List<RecommendationCard> =
        active().getDailyRecommendations(forceRefresh)

    override suspend fun refreshDailyBatch(): List<RecommendationCard> = active().refreshDailyBatch()

    override suspend fun swipe(card: RecommendationCard, like: Boolean): SwipeResult =
        active().swipe(card, like)

    override suspend fun sendMessage(matchId: String, text: String): ChatMessage =
        active().sendMessage(matchId, text)

    override suspend fun sendImageMessage(matchId: String, bytes: ByteArray, mimeType: String): ChatMessage =
        active().sendImageMessage(matchId, bytes, mimeType)

    override suspend fun blockMatch(matchId: String) = active().blockMatch(matchId)
    override suspend fun reportMatch(matchId: String) = active().reportMatch(matchId)

    override suspend fun register(credentials: AuthCredentials): Result<OnlineSettings> =
        remote.register(credentials)

    override suspend fun login(credentials: AuthCredentials): Result<OnlineSettings> =
        remote.login(credentials)

    override suspend fun sendSmsCode(phone: String): Result<String?> =
        remote.sendSmsCode(phone)

    override suspend fun loginWithSms(phone: String, code: String): Result<OnlineSettings> =
        remote.loginWithSms(phone, code)

    override suspend fun logout() {
        remote.logout()
        local.logout()
    }

    override suspend fun deleteAccount(): Result<Unit> {
        val settings = onlineSettingsFlow.first()
        val result = if (settings.canUseOnline) remote.deleteAccount() else local.deleteAccount()
        if (result.isSuccess) {
            remote.disconnectRealtime()
            local.logout()
        }
        return result
    }

    override suspend fun syncProfileFromRemote(): Result<UserPersona> = remote.syncProfileFromRemote()

    override fun ensureRealtimeConnected() = remote.ensureRealtimeConnected()
    override fun disconnectRealtime() = remote.disconnectRealtime()

    override suspend fun resetSwipesForDemo() = active().resetSwipesForDemo()
}
