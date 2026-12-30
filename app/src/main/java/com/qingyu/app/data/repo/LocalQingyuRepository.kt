package com.qingyu.app.data.repo

import android.content.Context
import com.qingyu.app.data.ai.LlmApiClient
import com.qingyu.app.data.ai.LocalAiEngine
import com.qingyu.app.data.demo.DemoProfiles
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.MatchEntity
import com.qingyu.app.data.local.MessageEntity
import com.qingyu.app.data.local.SwipeEntity
import com.qingyu.app.data.local.UserPreferencesStore
import com.qingyu.app.domain.matching.DailyBatchPlanner
import com.qingyu.app.domain.matching.MatchStateMachine
import com.qingyu.app.domain.matching.PreferenceMatcher
import com.qingyu.app.domain.matching.SwipeAction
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
import com.qingyu.app.util.ActiveChatTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalQingyuRepository(
    private val db: AppDatabase,
    private val prefs: UserPreferencesStore,
    private val appContext: Context? = null,
    private val llm: LlmApiClient = LlmApiClient()
) : QingyuRepository {

    override val personaFlow: Flow<UserPersona> = prefs.personaFlow
    override val filtersFlow: Flow<PreferenceFilters> = prefs.filtersFlow
    override val llmConfigFlow: Flow<LlmConfig> = prefs.llmConfigFlow
    override val onlineSettingsFlow: Flow<OnlineSettings> = prefs.onlineSettingsFlow
    override val notificationsEnabledFlow: Flow<Boolean> = prefs.notificationsEnabledFlow
    override val consentAcceptedFlow: Flow<Boolean> = prefs.consentAcceptedFlow

    override val matchesFlow: Flow<List<MatchSession>> =
        db.matchDao().observeAll().map { list ->
            MatchStateMachine.visibleInMessages(list.map { it.toDomain() })
        }

    override fun observeMatch(matchId: String): Flow<MatchSession?> =
        db.matchDao().observeById(matchId).map { it?.toDomain() }

    override fun observeMessages(matchId: String): Flow<List<ChatMessage>> =
        db.messageDao().observeMessages(matchId).map { list ->
            list.map {
                ChatMessage(
                    id = it.id,
                    matchId = it.matchId,
                    senderIsMe = it.senderIsMe,
                    content = it.content,
                    createdAt = it.createdAt,
                    messageType = it.messageType.ifBlank { "text" },
                    imageUrl = it.imageUrl
                )
            }
        }

    override suspend fun saveNickname(nickname: String) {
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(nickname = nickname.trim().ifBlank { "轻遇旅人" }))
    }

    override suspend fun savePersona(persona: UserPersona) = prefs.savePersona(persona)
    override suspend fun saveFilters(filters: PreferenceFilters) = prefs.saveFilters(filters)
    override suspend fun saveLlmConfig(config: LlmConfig) = prefs.saveLlmConfig(config)
    override suspend fun saveOnlineSettings(settings: OnlineSettings) = prefs.saveOnlineSettings(settings)
    override suspend fun setNotificationsEnabled(enabled: Boolean) = prefs.saveNotificationsEnabled(enabled)
    override suspend fun setConsentAccepted(accepted: Boolean) = prefs.saveConsentAccepted(accepted)

    override suspend fun updateAvatar(imageBytes: ByteArray, mimeType: String): String {
        val ctx = appContext ?: throw IllegalStateException("本地头像需要应用上下文")
        val dir = File(ctx.filesDir, "avatars").apply { mkdirs() }
        val ext = imageExt(mimeType)
        val file = File(dir, "me.$ext")
        file.writeBytes(imageBytes)
        val path = file.absolutePath
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(avatarUrl = path))
        return path
    }

    override suspend fun addPhoto(bytes: ByteArray, mimeType: String): List<String> {
        val ctx = appContext ?: throw IllegalStateException("本地相册需要应用上下文")
        val current = prefs.personaFlow.first()
        if (current.photos.size >= MAX_PHOTOS) {
            throw IllegalStateException("生活相册最多 ${MAX_PHOTOS} 张")
        }
        val dir = File(ctx.filesDir, "photos").apply { mkdirs() }
        val file = File(dir, "p_${System.currentTimeMillis()}.${imageExt(mimeType)}")
        file.writeBytes(bytes)
        val photos = current.photos + file.absolutePath
        prefs.savePersona(current.copy(photos = photos))
        return photos
    }

    override suspend fun removePhoto(photoIdOrUrl: String): List<String> {
        val current = prefs.personaFlow.first()
        val target = current.photos.firstOrNull { matchesPhoto(it, photoIdOrUrl) }
            ?: throw IllegalStateException("照片不存在")
        runCatching { File(target).takeIf { it.exists() }?.delete() }
        val photos = current.photos.filterNot { it == target }
        prefs.savePersona(current.copy(photos = photos))
        return photos
    }

    override suspend fun markConversationRead(matchId: String) {
        db.matchDao().clearUnread(matchId)
    }

    override suspend fun mediaBaseUrl(): String = ""

    override suspend fun nextOnboardingAssistantReply(
        nickname: String,
        turns: List<OnboardingTurn>,
        questionIndex: Int
    ): String {
        val fallback = if (questionIndex == 0) {
            "你好，$nickname～" +
                LocalAiEngine.onboardingAssistantMessage(0).removePrefix("你好呀～")
        } else {
            LocalAiEngine.onboardingAssistantMessage(questionIndex)
        }
        val config = prefs.llmConfigFlow.first()
        if (!config.isConfigured) return fallback

        val history = turns.map { it.role to it.content }
        val result = llm.chatCompletion(
            config = config,
            systemPrompt = """
                你是「轻遇」App 的中文引导助手，通过 3–5 轮轻松对话了解用户兴趣、沟通风格、想遇见的人、城市与节奏。
                每次只问一个自然问题，语气温暖简短，不要列清单，不要提自己是 AI。
                当前是第 ${questionIndex + 1} 轮（共 ${LocalAiEngine.onboardingTotalTurns()} 轮）。
                用户昵称：$nickname
            """.trimIndent(),
            messages = history.ifEmpty { listOf("user" to "开始引导") }
        )
        return result.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    override suspend fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>): UserPersona {
        val existing = prefs.personaFlow.first()
        val config = prefs.llmConfigFlow.first()
        val persona = extractPersonaWithOptionalLlm(nickname, turns, existing, config)
        prefs.savePersona(persona)
        val filters = prefs.filtersFlow.first()
        if (persona.city.isNotBlank() && filters.city.isBlank()) {
            prefs.saveFilters(filters.copy(city = persona.city))
        }
        prefs.clearDailyBatch()
        prefs.clearDailyShown()
        return persona
    }

    private suspend fun extractPersonaWithOptionalLlm(
        nickname: String,
        turns: List<OnboardingTurn>,
        existing: UserPersona,
        config: LlmConfig
    ): UserPersona {
        val local = LocalAiEngine.buildPersonaFromTurns(nickname, turns, existing)
        if (!config.isConfigured) return local

        val transcript = turns.joinToString("\n") { "${it.role}: ${it.content}" }
        val result = llm.chatCompletion(
            config = config,
            systemPrompt = """
                根据对话提取「同频名片」JSON，只输出 JSON，键：
                nickname, age, gender(男/女/其他), city, interests(数组), communicationStyle,
                lookingFor, bio, tags(数组)。用简体中文。
            """.trimIndent(),
            messages = listOf("user" to "昵称优先用「$nickname」。对话：\n$transcript")
        )
        val raw = result.getOrNull() ?: return local
        return parsePersonaJson(raw, nickname, local) ?: local
    }

    private fun parsePersonaJson(raw: String, nickname: String, fallback: UserPersona): UserPersona? {
        return runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = JSONObject(raw.substring(start, end + 1))
            fun listOf(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
            fallback.copy(
                nickname = obj.optString("nickname").ifBlank { nickname },
                age = obj.optInt("age", fallback.age).coerceIn(18, 80),
                gender = com.qingyu.app.domain.model.Gender.fromLabel(
                    obj.optString("gender").ifBlank { fallback.gender.label }
                ),
                city = obj.optString("city").ifBlank { fallback.city },
                interests = listOf("interests").ifEmpty { fallback.interests },
                communicationStyle = obj.optString("communicationStyle")
                    .ifBlank { fallback.communicationStyle },
                lookingFor = obj.optString("lookingFor").ifBlank { fallback.lookingFor },
                bio = obj.optString("bio").ifBlank { fallback.bio },
                tags = listOf("tags").ifEmpty { fallback.tags },
                onboardingCompleted = true
            )
        }.getOrNull()
    }

    override suspend fun resetOnboardingForRefresh() {
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(onboardingCompleted = false))
    }

    override suspend fun getDailyRecommendations(forceRefresh: Boolean): List<RecommendationCard> {
        val persona = prefs.personaFlow.first()
        val filters = prefs.filtersFlow.first()
        val today = todayKey()
        val (storedDate, storedIds) = prefs.dailyBatchFlow.first()
        val (shownDate, shownIds, exhausted) = prefs.dailyShownFlow.first()
        val excluded = (
            db.swipeDao().allPeerIds() + db.matchDao().allPeerIds()
            ).toSet()

        if (!forceRefresh) {
            if (exhausted && storedDate == today) {
                return emptyList()
            }
            if (storedDate == today && storedIds.isNotEmpty()) {
                val resolved = DailyBatchPlanner.resolveExistingBatch(
                    storedIds = storedIds,
                    poolById = { DemoProfiles.byId(it) },
                    excludedIds = excluded,
                    persona = persona,
                    filters = filters
                )
                if (resolved.exhausted) {
                    prefs.markDailyExhausted(true)
                }
                return resolved.cards
            }
            return persistNewBatch(
                persona = persona,
                filters = filters,
                today = today,
                excluded = excluded,
                alreadyShownToday = emptySet(),
                preferUnseen = false
            )
        }

        val seenToday = if (shownDate == today) shownIds.toSet() else emptySet()
        return persistNewBatch(
            persona = persona,
            filters = filters,
            today = today,
            excluded = excluded,
            alreadyShownToday = seenToday,
            preferUnseen = true
        )
    }

    override suspend fun refreshDailyBatch(): List<RecommendationCard> =
        getDailyRecommendations(forceRefresh = true)

    private suspend fun persistNewBatch(
        persona: UserPersona,
        filters: PreferenceFilters,
        today: String,
        excluded: Set<String>,
        alreadyShownToday: Set<String>,
        preferUnseen: Boolean
    ): List<RecommendationCard> {
        val planned = DailyBatchPlanner.createBatch(
            pool = DemoProfiles.all,
            persona = persona,
            filters = filters,
            excludedIds = excluded,
            alreadyShownToday = alreadyShownToday,
            preferUnseen = preferUnseen,
            limit = DEFAULT_BATCH_SIZE
        )
        if (planned.exhausted || planned.cards.isEmpty()) {
            prefs.markDailyExhausted(true)
            prefs.saveDailyBatch(today, emptyList())
            return emptyList()
        }
        val ids = planned.cards.map { it.profile.id }
        prefs.saveDailyBatch(today, ids)
        prefs.appendDailyShown(today, ids)
        prefs.markDailyExhausted(false)
        return planned.cards
    }

    override suspend fun swipe(card: RecommendationCard, like: Boolean): SwipeResult {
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
            }
            SwipeResult.AlreadyHandled -> Unit
        }
        return result
    }

    override suspend fun sendMessage(matchId: String, text: String): ChatMessage {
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
        if (ActiveChatTracker.openMatchId == matchId) {
            db.matchDao().updatePreview(matchId, replyText, replyAt)
            db.matchDao().clearUnread(matchId)
        } else {
            db.matchDao().updatePreviewAndBumpUnread(matchId, replyText, replyAt, delta = 1)
        }
        return outgoing
    }

    override suspend fun sendImageMessage(matchId: String, bytes: ByteArray, mimeType: String): ChatMessage {
        val ctx = appContext ?: throw IllegalStateException("本地图片消息需要应用上下文")
        val dir = File(ctx.filesDir, "chat").apply { mkdirs() }
        val file = File(dir, "img_${System.currentTimeMillis()}.${imageExt(mimeType)}")
        file.writeBytes(bytes)
        val now = System.currentTimeMillis()
        val outgoing = ChatMessage(
            id = MatchStateMachine.newMessageId(),
            matchId = matchId,
            senderIsMe = true,
            content = IMAGE_PREVIEW,
            createdAt = now,
            messageType = "image",
            imageUrl = file.absolutePath
        )
        db.messageDao().insert(outgoing.toEntity())
        db.matchDao().updatePreview(matchId, IMAGE_PREVIEW, now)

        val match = db.matchDao().getById(matchId) ?: return outgoing
        val peer = DemoProfiles.byId(match.peerId)
        val llmConfig = prefs.llmConfigFlow.first()
        val replyText = generateReply(
            llmConfig = llmConfig,
            peerNickname = match.peerNickname,
            peer = peer,
            icebreaker = match.icebreaker,
            lastUserMessage = IMAGE_PREVIEW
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
        if (ActiveChatTracker.openMatchId == matchId) {
            db.matchDao().updatePreview(matchId, replyText, replyAt)
            db.matchDao().clearUnread(matchId)
        } else {
            db.matchDao().updatePreviewAndBumpUnread(matchId, replyText, replyAt, delta = 1)
        }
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

    override suspend fun blockMatch(matchId: String) {
        db.matchDao().block(matchId)
    }

    override suspend fun reportMatch(matchId: String) {
        db.matchDao().report(matchId)
    }

    override suspend fun register(credentials: AuthCredentials): Result<OnlineSettings> =
        Result.failure(IllegalStateException("本地演示模式无需注册，请先开启联机模式"))

    override suspend fun login(credentials: AuthCredentials): Result<OnlineSettings> =
        Result.failure(IllegalStateException("本地演示模式无需登录，请先开启联机模式"))

    override suspend fun sendSmsCode(phone: String): Result<String?> =
        Result.failure(IllegalStateException("离线模式不支持验证码登录"))

    override suspend fun loginWithSms(phone: String, code: String): Result<OnlineSettings> =
        Result.failure(IllegalStateException("离线模式不支持验证码登录"))

    override suspend fun logout() {
        prefs.clearAuthSession()
    }

    override suspend fun deleteAccount(): Result<Unit> = runCatching {
        db.messageDao().clearAll()
        db.matchDao().clearAll()
        db.swipeDao().clearAll()
        prefs.clearAllLocalData()
        appContext?.let { ctx ->
            listOf("avatars", "photos", "chat").forEach { name ->
                File(ctx.filesDir, name).deleteRecursively()
            }
        }
    }

    override suspend fun syncProfileFromRemote(): Result<UserPersona> =
        Result.failure(IllegalStateException("本地模式无远程资料"))

    override fun ensureRealtimeConnected() = Unit
    override fun disconnectRealtime() = Unit

    override suspend fun resetSwipesForDemo() {
        db.swipeDao().clearAll()
        prefs.clearDailyBatch()
        prefs.clearDailyShown()
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

    private fun MatchEntity.toDomain() = MatchSession(
        matchId = matchId,
        peerId = peerId,
        peerNickname = peerNickname,
        peerAge = peerAge,
        peerCity = peerCity,
        peerAvatarUrl = peerAvatarUrl,
        icebreaker = icebreaker,
        matchReason = matchReason,
        createdAt = createdAt,
        blocked = blocked,
        reported = reported,
        lastMessagePreview = lastMessagePreview,
        lastMessageAt = lastMessageAt,
        unreadCount = unreadCount
    )

    private fun MatchSession.toEntity() = MatchEntity(
        matchId = matchId,
        peerId = peerId,
        peerNickname = peerNickname,
        peerAge = peerAge,
        peerCity = peerCity,
        peerAvatarUrl = peerAvatarUrl,
        icebreaker = icebreaker,
        matchReason = matchReason,
        createdAt = createdAt,
        blocked = blocked,
        reported = reported,
        lastMessagePreview = lastMessagePreview,
        lastMessageAt = lastMessageAt,
        unreadCount = unreadCount
    )

    private fun ChatMessage.toEntity() = MessageEntity(
        id = id,
        matchId = matchId,
        senderIsMe = senderIsMe,
        content = content,
        createdAt = createdAt,
        messageType = messageType.ifBlank { "text" },
        imageUrl = imageUrl
    )

    private fun imageExt(mimeType: String): String = when {
        mimeType.contains("png") -> "png"
        mimeType.contains("webp") -> "webp"
        else -> "jpg"
    }

    private fun matchesPhoto(stored: String, photoIdOrUrl: String): Boolean {
        if (stored == photoIdOrUrl) return true
        val storedName = File(stored).name
        val queryName = File(photoIdOrUrl).name
        return storedName.isNotBlank() && storedName == queryName
    }

    companion object {
        private const val DEFAULT_BATCH_SIZE = 5
        private const val MAX_PHOTOS = 4
        private const val IMAGE_PREVIEW = "[图片]"
    }
}
