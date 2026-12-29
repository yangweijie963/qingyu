package com.qingyu.app.data

import com.qingyu.app.data.ai.LlmApiClient
import com.qingyu.app.data.ai.LocalAiEngine
import com.qingyu.app.data.demo.DemoProfiles
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.MatchEntity
import com.qingyu.app.data.local.MessageEntity
import com.qingyu.app.data.local.SwipeEntity
import com.qingyu.app.data.local.UserPreferencesStore
import com.qingyu.app.domain.matching.MatchStateMachine
import com.qingyu.app.domain.matching.PreferenceMatcher
import com.qingyu.app.domain.matching.SwipeAction
import com.qingyu.app.domain.matching.SwipeResult
import com.qingyu.app.domain.model.ChatMessage
import com.qingyu.app.domain.model.LlmConfig
import com.qingyu.app.domain.model.MatchSession
import com.qingyu.app.domain.model.OnboardingTurn
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.domain.model.UserPersona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class QingyuRepository(
    private val db: AppDatabase,
    private val prefs: UserPreferencesStore,
    private val llm: LlmApiClient = LlmApiClient()
) {
    val personaFlow: Flow<UserPersona> = prefs.personaFlow
    val filtersFlow: Flow<PreferenceFilters> = prefs.filtersFlow
    val llmConfigFlow: Flow<LlmConfig> = prefs.llmConfigFlow

    val matchesFlow: Flow<List<MatchSession>> =
        db.matchDao().observeAll().map { list ->
            MatchStateMachine.visibleInMessages(list.map { it.toDomain() })
        }

    fun observeMatch(matchId: String): Flow<MatchSession?> =
        db.matchDao().observeById(matchId).map { it?.toDomain() }

    fun observeMessages(matchId: String): Flow<List<ChatMessage>> =
        db.messageDao().observeMessages(matchId).map { list ->
            list.map {
                ChatMessage(
                    id = it.id,
                    matchId = it.matchId,
                    senderIsMe = it.senderIsMe,
                    content = it.content,
                    createdAt = it.createdAt
                )
            }
        }

    suspend fun saveNickname(nickname: String) {
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(nickname = nickname.trim().ifBlank { "轻遇旅人" }))
    }

    suspend fun savePersona(persona: UserPersona) = prefs.savePersona(persona)
    suspend fun saveFilters(filters: PreferenceFilters) = prefs.saveFilters(filters)
    suspend fun saveLlmConfig(config: LlmConfig) = prefs.saveLlmConfig(config)

    suspend fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>): UserPersona {
        val existing = prefs.personaFlow.first()
        val persona = LocalAiEngine.buildPersonaFromTurns(nickname, turns, existing)
        prefs.savePersona(persona)
        // Align filter city with persona city by default
        val filters = prefs.filtersFlow.first()
        if (persona.city.isNotBlank() && filters.city.isBlank()) {
            prefs.saveFilters(filters.copy(city = persona.city))
        }
        prefs.clearDailyBatch()
        return persona
    }

    suspend fun resetOnboardingForRefresh() {
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(onboardingCompleted = false))
    }

    suspend fun getDailyRecommendations(forceRefresh: Boolean = false): List<RecommendationCard> {
        val persona = prefs.personaFlow.first()
        val filters = prefs.filtersFlow.first()
        val today = todayKey()
        val (storedDate, storedIds) = prefs.dailyBatchFlow.first()
        val excluded = (
            db.swipeDao().allPeerIds() + db.matchDao().allPeerIds()
            ).toSet()

        if (!forceRefresh && storedDate == today && storedIds.isNotEmpty()) {
            val remaining = storedIds
                .mapNotNull { id -> DemoProfiles.byId(id) }
                .filter { it.id !in excluded }
            if (remaining.isNotEmpty()) {
                return remaining.map { profile ->
                    val score = PreferenceMatcher.score(profile, persona, filters)
                    RecommendationCard(
                        profile = profile,
                        matchScore = score,
                        matchReason = PreferenceMatcher.buildMatchReason(
                            profile, persona, filters, score
                        ),
                        icebreaker = PreferenceMatcher.buildIcebreaker(profile, persona)
                    )
                }
            }
        }

        val ranked = PreferenceMatcher.rankRecommendations(
            pool = DemoProfiles.all,
            persona = persona,
            filters = filters,
            excludedIds = excluded,
            limit = 5
        )
        prefs.saveDailyBatch(today, ranked.map { it.profile.id })
        return ranked
    }

    suspend fun swipe(card: RecommendationCard, like: Boolean): SwipeResult {
        val action = if (like) SwipeAction.LIKE else SwipeAction.SKIP
        val matched = db.matchDao().allPeerIds().toSet()
        val swiped = db.swipeDao().allPeerIds().toSet()
        val result = MatchStateMachine.onSwipe(
            card = card,
            action = action,
            alreadyMatchedPeerIds = matched,
            alreadySkippedOrLiked = swiped
        )
        when (result) {
            is SwipeResult.Skipped, is SwipeResult.LikedWaiting -> {
                db.swipeDao().upsert(
                    SwipeEntity(
                        peerId = card.profile.id,
                        liked = like,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            is SwipeResult.MutualMatch -> {
                db.swipeDao().upsert(
                    SwipeEntity(
                        peerId = card.profile.id,
                        liked = true,
                        createdAt = System.currentTimeMillis()
                    )
                )
                db.matchDao().upsert(result.session.toEntity())
                // Seed chat with icebreaker as system-friendly first peer nudge later if needed
            }
            SwipeResult.AlreadyHandled -> Unit
        }
        return result
    }

    suspend fun sendMessage(matchId: String, text: String): ChatMessage {
        val now = System.currentTimeMillis()
        val outgoing = ChatMessage(
            id = MatchStateMachine.newMessageId(),
            matchId = matchId,
            senderIsMe = true,
            content = text,
            createdAt = now
        )
        db.messageDao().insert(outgoing.toEntity())
        db.matchDao().updatePreview(matchId, text, now)

        // Generate reply
        val match = db.matchDao().getById(matchId) ?: return outgoing
        val peer = DemoProfiles.byId(match.peerId)
        val llmConfig = prefs.llmConfigFlow.first()
        val replyText = generateReply(
            llmConfig = llmConfig,
            peerNickname = match.peerNickname,
            peer = peer,
            icebreaker = match.icebreaker,
            lastUserMessage = text
        )
        val replyAt = System.currentTimeMillis() + 400
        val reply = ChatMessage(
            id = MatchStateMachine.newMessageId(),
            matchId = matchId,
            senderIsMe = false,
            content = replyText,
            createdAt = replyAt
        )
        db.messageDao().insert(reply.toEntity())
        db.matchDao().updatePreview(matchId, replyText, replyAt)
        return outgoing
    }

    private suspend fun generateReply(
        llmConfig: LlmConfig,
        peerNickname: String,
        peer: com.qingyu.app.domain.model.DemoProfile?,
        icebreaker: String,
        lastUserMessage: String
    ): String {
        if (llmConfig.isConfigured && peer != null) {
            val result = llm.chatCompletion(
                config = llmConfig,
                systemPrompt = """
                    你正在扮演轻遇 App 中的用户「$peerNickname」。
                    你的资料：${peer.bio}；兴趣：${peer.interests.joinToString("、")}；
                    沟通风格：${peer.communicationStyle}。
                    用简体中文回复，语气自然、温暖、短一些（1-3句），不要提自己是AI。
                    你们的破冰话题是：$icebreaker
                """.trimIndent(),
                messages = listOf("user" to lastUserMessage)
            )
            result.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return if (peer != null) {
            LocalAiEngine.chatReply(peer, icebreaker, emptyList(), lastUserMessage)
        } else {
            "嗯嗯，我在听～你继续说。"
        }
    }

    suspend fun blockMatch(matchId: String) {
        db.matchDao().block(matchId)
    }

    suspend fun reportMatch(matchId: String) {
        db.matchDao().report(matchId)
    }

    suspend fun refreshDailyBatch() {
        prefs.clearDailyBatch()
        // Optionally clear today's swipes for demo convenience? Keep swipes; just re-rank remaining.
        getDailyRecommendations(forceRefresh = true)
    }

    /** Demo helper: clear swipe history so recommendations refill. */
    suspend fun resetSwipesForDemo() {
        db.swipeDao().clearAll()
        prefs.clearDailyBatch()
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

    private fun MatchEntity.toDomain() = MatchSession(
        matchId = matchId,
        peerId = peerId,
        peerNickname = peerNickname,
        peerAge = peerAge,
        peerCity = peerCity,
        icebreaker = icebreaker,
        matchReason = matchReason,
        createdAt = createdAt,
        blocked = blocked,
        reported = reported,
        lastMessagePreview = lastMessagePreview,
        lastMessageAt = lastMessageAt
    )

    private fun MatchSession.toEntity() = MatchEntity(
        matchId = matchId,
        peerId = peerId,
        peerNickname = peerNickname,
        peerAge = peerAge,
        peerCity = peerCity,
        icebreaker = icebreaker,
        matchReason = matchReason,
        createdAt = createdAt,
        blocked = blocked,
        reported = reported,
        lastMessagePreview = lastMessagePreview,
        lastMessageAt = lastMessageAt
    )

    private fun ChatMessage.toEntity() = MessageEntity(
        id = id,
        matchId = matchId,
        senderIsMe = senderIsMe,
        content = content,
        createdAt = createdAt
    )
}
