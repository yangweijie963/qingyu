package com.qingyu.app.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qingyu.app.data.repo.QingyuRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(private val repo: QingyuRepository) : ViewModel() {

    val persona: StateFlow<UserPersona> = repo.personaFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, UserPersona()
    )
    val filters: StateFlow<PreferenceFilters> = repo.filtersFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, PreferenceFilters()
    )
    val llmConfig: StateFlow<LlmConfig> = repo.llmConfigFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, LlmConfig()
    )
    val onlineSettings: StateFlow<OnlineSettings> = repo.onlineSettingsFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, OnlineSettings()
    )
    val matches: StateFlow<List<MatchSession>> = repo.matchesFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList()
    )

    val notificationsEnabled: StateFlow<Boolean> = repo.notificationsEnabledFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, true
    )

    val consentAccepted: StateFlow<Boolean> = repo.consentAcceptedFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, false
    )

    private val _mediaBaseUrl = MutableStateFlow("")
    val mediaBaseUrl: StateFlow<String> = _mediaBaseUrl.asStateFlow()

    private val _recommendations = MutableStateFlow<List<RecommendationCard>>(emptyList())
    val recommendations: StateFlow<List<RecommendationCard>> = _recommendations.asStateFlow()

    private val _dailyExhausted = MutableStateFlow(false)
    val dailyExhausted: StateFlow<Boolean> = _dailyExhausted.asStateFlow()

    private val _loadingRecs = MutableStateFlow(false)
    val loadingRecs: StateFlow<Boolean> = _loadingRecs.asStateFlow()

    private val _mutualMatch = MutableStateFlow<MatchSession?>(null)
    val mutualMatch: StateFlow<MatchSession?> = _mutualMatch.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _bootstrapped = MutableStateFlow(false)
    val bootstrapped: StateFlow<Boolean> = _bootstrapped.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repo.personaFlow.first()
            _bootstrapped.value = true
            refreshRecommendationsInternal(force = false)
            val settings = repo.onlineSettingsFlow.first()
            _mediaBaseUrl.value = repo.mediaBaseUrl()
            if (settings.canUseOnline) {
                repo.ensureRealtimeConnected()
            }
        }
        viewModelScope.launch {
            repo.onlineSettingsFlow.collect {
                _mediaBaseUrl.value = repo.mediaBaseUrl()
            }
        }
    }

    fun updateAvatar(bytes: ByteArray, mimeType: String) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.updateAvatar(bytes, mimeType) }
                .onSuccess { _statusMessage.value = "头像已更新" }
                .onFailure { _statusMessage.value = it.message ?: "头像更新失败" }
            _busy.value = false
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setNotificationsEnabled(enabled)
        }
    }

    fun setConsentAccepted(accepted: Boolean) {
        viewModelScope.launch {
            repo.setConsentAccepted(accepted)
        }
    }

    fun addPhoto(bytes: ByteArray, mimeType: String) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.addPhoto(bytes, mimeType) }
                .onSuccess { _statusMessage.value = "照片已添加" }
                .onFailure { _statusMessage.value = it.message ?: "照片上传失败" }
            _busy.value = false
        }
    }

    fun removePhoto(photoIdOrUrl: String) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.removePhoto(photoIdOrUrl) }
                .onSuccess { _statusMessage.value = "照片已删除" }
                .onFailure { _statusMessage.value = it.message ?: "照片删除失败" }
            _busy.value = false
        }
    }

    fun markConversationRead(matchId: String) {
        viewModelScope.launch {
            runCatching { repo.markConversationRead(matchId) }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun saveNickname(nickname: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repo.saveNickname(nickname) }
                .onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }

    fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                repo.completeOnboarding(nickname, turns)
                refreshRecommendationsInternal(force = true)
            }.onFailure { _statusMessage.value = it.message }
            _busy.value = false
            onDone()
        }
    }

    fun requestOnboardingReply(
        nickname: String,
        turns: List<OnboardingTurn>,
        questionIndex: Int,
        onResult: (String) -> Unit
    ) {
        viewModelScope.launch {
            val reply = runCatching {
                repo.nextOnboardingAssistantReply(nickname, turns, questionIndex)
            }.getOrElse {
                _statusMessage.value = it.message
                com.qingyu.app.data.ai.LocalAiEngine.onboardingAssistantMessage(questionIndex)
            }
            onResult(reply)
        }
    }

    fun redoOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            repo.resetOnboardingForRefresh()
            onDone()
        }
    }

    fun savePersona(persona: UserPersona, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repo.savePersona(persona.copy(onboardingCompleted = true))
                refreshRecommendationsInternal(force = true)
            }.onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }

    fun saveFilters(filters: PreferenceFilters, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repo.saveFilters(filters)
                refreshRecommendationsInternal(force = true)
            }.onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }

    fun saveLlmConfig(config: LlmConfig, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveLlmConfig(config)
            onDone()
        }
    }

    fun saveOnlineSettings(settings: OnlineSettings, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repo.saveOnlineSettings(settings)
                refreshRecommendationsInternal(force = true)
            }.onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }

    fun register(username: String, password: String, phone: String = "", onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repo.register(AuthCredentials(username, password, phone))
            result.onSuccess {
                repo.saveOnlineSettings(it.copy(mode = AppMode.ONLINE))
                _statusMessage.value = "注册成功，已进入联机模式"
                refreshRecommendationsInternal(force = true)
                onDone(true)
            }.onFailure {
                _statusMessage.value = it.message ?: "注册失败"
                onDone(false)
            }
            _busy.value = false
        }
    }

    fun login(username: String, password: String, phone: String = "", onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repo.login(AuthCredentials(username, password, phone))
            result.onSuccess {
                repo.saveOnlineSettings(it.copy(mode = AppMode.ONLINE))
                _statusMessage.value = "登录成功"
                refreshRecommendationsInternal(force = true)
                onDone(true)
            }.onFailure {
                _statusMessage.value = it.message ?: "登录失败"
                onDone(false)
            }
            _busy.value = false
        }
    }

    fun sendSmsCode(phone: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repo.sendSmsCode(phone)
            result.onSuccess { devCode ->
                _statusMessage.value = if (!devCode.isNullOrBlank()) {
                    "验证码已发送：$devCode"
                } else {
                    "验证码已发送"
                }
                onDone(true)
            }.onFailure {
                _statusMessage.value = it.message ?: "验证码发送失败"
                onDone(false)
            }
            _busy.value = false
        }
    }

    fun loginWithSms(phone: String, code: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repo.loginWithSms(phone, code)
            result.onSuccess {
                repo.saveOnlineSettings(it.copy(mode = AppMode.ONLINE))
                _statusMessage.value = "登录成功"
                refreshRecommendationsInternal(force = true)
                onDone(true)
            }.onFailure {
                _statusMessage.value = it.message ?: "登录失败"
                onDone(false)
            }
            _busy.value = false
        }
    }

    fun logout(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.logout()
            val current = onlineSettings.value
            repo.saveOnlineSettings(
                current.copy(mode = AppMode.LOCAL, accessToken = "", userId = "", username = "")
            )
            _statusMessage.value = "已退出联机账号，回到本地演示"
            refreshRecommendationsInternal(force = true)
            onDone()
        }
    }

    fun deleteAccount(onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repo.deleteAccount()
            result.onSuccess {
                val current = onlineSettings.value
                repo.saveOnlineSettings(
                    current.copy(mode = AppMode.LOCAL, accessToken = "", userId = "", username = "")
                )
                _statusMessage.value = "账号已注销"
                _recommendations.value = emptyList()
                refreshRecommendationsInternal(force = true)
                onDone(true)
            }.onFailure {
                _statusMessage.value = it.message ?: "注销失败"
                onDone(false)
            }
            _busy.value = false
        }
    }

    fun refreshRecommendations(force: Boolean = false) {
        viewModelScope.launch { refreshRecommendationsInternal(force) }
    }

    private suspend fun refreshRecommendationsInternal(force: Boolean) {
        _loadingRecs.value = true
        runCatching {
            val cards = repo.getDailyRecommendations(forceRefresh = force)
            _recommendations.value = cards
            _dailyExhausted.value = cards.isEmpty()
        }.onFailure {
            _statusMessage.value = it.message
            _dailyExhausted.value = false
        }
        _loadingRecs.value = false
    }

    fun forceNewBatch() {
        viewModelScope.launch {
            _loadingRecs.value = true
            runCatching {
                val cards = repo.refreshDailyBatch()
                _recommendations.value = cards
                _dailyExhausted.value = cards.isEmpty()
                if (cards.isEmpty()) {
                    _statusMessage.value = "今日可推荐的新朋友暂时看完啦"
                }
            }.onFailure { _statusMessage.value = it.message }
            _loadingRecs.value = false
        }
    }

    fun resetSwipesAndRefresh() {
        viewModelScope.launch {
            repo.resetSwipesForDemo()
            refreshRecommendationsInternal(force = true)
        }
    }

    fun onLike(card: RecommendationCard) = handleSwipe(card, like = true)
    fun onSkip(card: RecommendationCard) = handleSwipe(card, like = false)

    private fun handleSwipe(card: RecommendationCard, like: Boolean) {
        viewModelScope.launch {
            runCatching {
                when (val result = repo.swipe(card, like)) {
                    is SwipeResult.MutualMatch -> _mutualMatch.value = result.session
                    else -> Unit
                }
            }.onFailure { _statusMessage.value = it.message }
            _recommendations.value = _recommendations.value.filter { it.profile.id != card.profile.id }
            // Do NOT auto-load another batch when empty — show「今日推荐已看完」.
            if (_recommendations.value.isEmpty()) {
                _dailyExhausted.value = true
            }
        }
    }

    fun dismissMatchDialog() {
        _mutualMatch.value = null
    }

    fun observeMessages(matchId: String): StateFlow<List<ChatMessage>> {
        val flow = MutableStateFlow<List<ChatMessage>>(emptyList())
        viewModelScope.launch {
            repo.ensureRealtimeConnected()
            repo.observeMessages(matchId).collect { flow.value = it }
        }
        return flow
    }

    fun observeMatch(matchId: String): StateFlow<MatchSession?> {
        val flow = MutableStateFlow<MatchSession?>(null)
        viewModelScope.launch {
            repo.observeMatch(matchId).collect { flow.value = it }
        }
        return flow
    }

    fun sendMessage(matchId: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.sendMessage(matchId, text.trim()) }
                .onFailure { _statusMessage.value = it.message }
            _busy.value = false
        }
    }

    fun sendImageMessage(matchId: String, bytes: ByteArray, mimeType: String) {
        if (bytes.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.sendImageMessage(matchId, bytes, mimeType) }
                .onFailure { _statusMessage.value = it.message }
            _busy.value = false
        }
    }

    fun block(matchId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repo.blockMatch(matchId) }
                .onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }

    fun report(matchId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repo.reportMatch(matchId) }
                .onFailure { _statusMessage.value = it.message }
            onDone()
        }
    }
}

class AppViewModelFactory(
    private val repository: QingyuRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
            return AppViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel ${modelClass.name}")
    }
}
