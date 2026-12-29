package com.qingyu.app.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qingyu.app.data.QingyuRepository
import com.qingyu.app.domain.matching.SwipeResult
import com.qingyu.app.domain.model.ChatMessage
import com.qingyu.app.domain.model.LlmConfig
import com.qingyu.app.domain.model.MatchSession
import com.qingyu.app.domain.model.OnboardingTurn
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
    val matches: StateFlow<List<MatchSession>> = repo.matchesFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList()
    )

    private val _recommendations = MutableStateFlow<List<RecommendationCard>>(emptyList())
    val recommendations: StateFlow<List<RecommendationCard>> = _recommendations.asStateFlow()

    private val _loadingRecs = MutableStateFlow(false)
    val loadingRecs: StateFlow<Boolean> = _loadingRecs.asStateFlow()

    private val _mutualMatch = MutableStateFlow<MatchSession?>(null)
    val mutualMatch: StateFlow<MatchSession?> = _mutualMatch.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _bootstrapped = MutableStateFlow(false)
    val bootstrapped: StateFlow<Boolean> = _bootstrapped.asStateFlow()

    init {
        viewModelScope.launch {
            // Wait for first DataStore emission before UI decides start destination.
            repo.personaFlow.first()
            _bootstrapped.value = true
            refreshRecommendationsInternal(force = false)
        }
    }

    fun saveNickname(nickname: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveNickname(nickname)
            onDone()
        }
    }

    fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            repo.completeOnboarding(nickname, turns)
            refreshRecommendationsInternal(force = true)
            _busy.value = false
            onDone()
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
            repo.savePersona(persona.copy(onboardingCompleted = true))
            refreshRecommendationsInternal(force = true)
            onDone()
        }
    }

    fun saveFilters(filters: PreferenceFilters, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveFilters(filters)
            refreshRecommendationsInternal(force = true)
            onDone()
        }
    }

    fun saveLlmConfig(config: LlmConfig, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveLlmConfig(config)
            onDone()
        }
    }

    fun refreshRecommendations(force: Boolean = false) {
        viewModelScope.launch { refreshRecommendationsInternal(force) }
    }

    private suspend fun refreshRecommendationsInternal(force: Boolean) {
        _loadingRecs.value = true
        _recommendations.value = repo.getDailyRecommendations(forceRefresh = force)
        _loadingRecs.value = false
    }

    fun forceNewBatch() {
        viewModelScope.launch {
            _loadingRecs.value = true
            repo.refreshDailyBatch()
            _recommendations.value = repo.getDailyRecommendations(forceRefresh = true)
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
            when (val result = repo.swipe(card, like)) {
                is SwipeResult.MutualMatch -> _mutualMatch.value = result.session
                else -> Unit
            }
            _recommendations.value = _recommendations.value.filter { it.profile.id != card.profile.id }
            if (_recommendations.value.isEmpty()) {
                refreshRecommendationsInternal(force = false)
            }
        }
    }

    fun dismissMatchDialog() {
        _mutualMatch.value = null
    }

    fun observeMessages(matchId: String): StateFlow<List<ChatMessage>> {
        // Per-screen collection via repo flow is preferred; expose helper for ChatScreen
        val flow = MutableStateFlow<List<ChatMessage>>(emptyList())
        viewModelScope.launch {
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
            repo.sendMessage(matchId, text.trim())
            _busy.value = false
        }
    }

    fun block(matchId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.blockMatch(matchId)
            onDone()
        }
    }

    fun report(matchId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.reportMatch(matchId)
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
