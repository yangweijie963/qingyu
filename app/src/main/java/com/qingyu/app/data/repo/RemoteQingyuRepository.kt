package com.qingyu.app.data.repo

import android.content.Context
import com.qingyu.app.data.local.AppDatabase
import com.qingyu.app.data.local.MatchEntity
import com.qingyu.app.data.local.MessageEntity
import com.qingyu.app.data.local.SwipeEntity
import com.qingyu.app.data.local.UserPreferencesStore
import com.qingyu.app.data.remote.ApiClientFactory
import com.qingyu.app.data.remote.ChatTurnDto
import com.qingyu.app.data.remote.ChatWebSocketClient
import com.qingyu.app.data.remote.LoginRequest
import com.qingyu.app.data.remote.MarkReadRequest
import com.qingyu.app.data.remote.MatchActionRequest
import com.qingyu.app.data.remote.MessageDto
import com.qingyu.app.data.remote.OnboardingChatRequest
import com.qingyu.app.data.remote.QingyuApi
import com.qingyu.app.data.remote.RegisterRequest
import com.qingyu.app.data.remote.SafetyRequest
import com.qingyu.app.data.remote.SendMessageRequest
import com.qingyu.app.data.remote.SmsLoginRequest
import com.qingyu.app.data.remote.SmsSendRequest
import com.qingyu.app.data.remote.WsEnvelope
import com.qingyu.app.data.remote.toCard
import com.qingyu.app.data.remote.toFilters
import com.qingyu.app.data.remote.toPersona
import com.qingyu.app.data.remote.toProfileDto
import com.qingyu.app.domain.matching.MatchStateMachine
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
import com.qingyu.app.notify.QingyuNotifier
import com.qingyu.app.util.ActiveChatTracker
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody

class RemoteQingyuRepository(
    private val db: AppDatabase,
    private val prefs: UserPreferencesStore,
    private val appContext: Context? = null,
    private val notifier: QingyuNotifier? = null,
    private val http: OkHttpClient = ApiClientFactory.httpClient(),
    private val moshi: Moshi = ApiClientFactory.moshi,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : QingyuRepository {

    private val ws = ChatWebSocketClient(http, scope)
    @Volatile private var apiCache: Pair<String, QingyuApi>? = null

    init {
        scope.launch {
            ws.incoming.collect { envelope -> persistIncoming(envelope) }
        }
    }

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

    private suspend fun api(): QingyuApi {
        val url = prefs.onlineSettingsFlow.first().backendBaseUrl
        val cached = apiCache
        if (cached != null && cached.first == url) return cached.second
        val created = ApiClientFactory.createApi(url, http)
        apiCache = url to created
        return created
    }

    private suspend fun bearer(): String {
        val token = prefs.onlineSettingsFlow.first().accessToken
        require(token.isNotBlank()) { "请先登录联机账号" }
        return "Bearer $token"
    }

    private suspend fun <T> remoteCall(block: suspend () -> T): T {
        return try {
            block()
        } catch (t: Throwable) {
            throw IllegalStateException(ApiClientFactory.chineseNetworkError(t), t)
        }
    }

    override suspend fun saveNickname(nickname: String) {
        val current = prefs.personaFlow.first()
        savePersona(current.copy(nickname = nickname.trim().ifBlank { "轻遇旅人" }))
    }

    override suspend fun setNotificationsEnabled(enabled: Boolean) = prefs.saveNotificationsEnabled(enabled)
    override suspend fun setConsentAccepted(accepted: Boolean) = prefs.saveConsentAccepted(accepted)

    override suspend fun updateAvatar(imageBytes: ByteArray, mimeType: String): String {
        val type = mimeType.ifBlank { "image/jpeg" }.toMediaTypeOrNull()
        val body = imageBytes.toRequestBody(type)
        val part = MultipartBody.Part.createFormData("file", "avatar.jpg", body)
        val profile = remoteCall { api().uploadAvatar(bearer(), part) }
        val current = prefs.personaFlow.first()
        val url = profile.avatarUrl
        prefs.savePersona(current.copy(avatarUrl = url, photos = profile.toPersona().photos.ifEmpty { current.photos }))
        return url.orEmpty()
    }

    override suspend fun addPhoto(bytes: ByteArray, mimeType: String): List<String> {
        val type = mimeType.ifBlank { "image/jpeg" }.toMediaTypeOrNull()
        val body = bytes.toRequestBody(type)
        val part = MultipartBody.Part.createFormData("file", "photo.${imageExt(mimeType)}", body)
        val profile = remoteCall { api().uploadPhoto(bearer(), part) }
        val persona = profile.toPersona()
        prefs.savePersona(persona)
        prefs.saveFilters(profile.toFilters())
        return persona.photos
    }

    override suspend fun removePhoto(photoIdOrUrl: String): List<String> {
        val photoId = resolvePhotoId(photoIdOrUrl)
        val profile = remoteCall { api().deletePhoto(bearer(), photoId) }
        val persona = profile.toPersona()
        prefs.savePersona(persona)
        prefs.saveFilters(profile.toFilters())
        return persona.photos
    }

    private suspend fun resolvePhotoId(photoIdOrUrl: String): String {
        val raw = photoIdOrUrl.trim()
        if (raw.isNotEmpty() && raw.all { it.isDigit() }) return raw
        val profile = remoteCall { api().getProfile(bearer()) }
        val match = profile.photos.firstOrNull { photo ->
            photo.id == raw || photo.url == raw || photo.url.endsWith(raw) || raw.endsWith(photo.url)
        } ?: throw IllegalStateException("照片不存在")
        return match.id
    }

    override suspend fun markConversationRead(matchId: String) {
        db.matchDao().clearUnread(matchId)
        runCatching {
            remoteCall { api().markRead(bearer(), matchId, MarkReadRequest()) }
        }
    }

    override suspend fun mediaBaseUrl(): String = prefs.onlineSettingsFlow.first().backendBaseUrl

    override suspend fun savePersona(persona: UserPersona) {
        prefs.savePersona(persona)
        val filters = prefs.filtersFlow.first()
        remoteCall {
            api().putProfile(bearer(), persona.toProfileDto(filters))
        }
    }

    override suspend fun saveFilters(filters: PreferenceFilters) {
        prefs.saveFilters(filters)
        val persona = prefs.personaFlow.first()
        remoteCall {
            api().putProfile(bearer(), persona.toProfileDto(filters))
        }
    }

    override suspend fun saveLlmConfig(config: LlmConfig) = prefs.saveLlmConfig(config)

    override suspend fun saveOnlineSettings(settings: OnlineSettings) {
        prefs.saveOnlineSettings(settings)
        apiCache = null
    }

    override suspend fun nextOnboardingAssistantReply(
        nickname: String,
        turns: List<OnboardingTurn>,
        questionIndex: Int
    ): String {
        val response = remoteCall {
            api().onboardingChat(
                bearer(),
                OnboardingChatRequest(
                    nickname = nickname,
                    messages = turns.map { ChatTurnDto(it.role, it.content) },
                    finished = false
                )
            )
        }
        return response.assistantMessage?.takeIf { it.isNotBlank() }
            ?: "继续聊聊你的兴趣或想遇见的人吧～"
    }

    override suspend fun completeOnboarding(nickname: String, turns: List<OnboardingTurn>): UserPersona {
        val response = remoteCall {
            api().onboardingChat(
                bearer(),
                OnboardingChatRequest(
                    nickname = nickname,
                    messages = turns.map { ChatTurnDto(it.role, it.content) },
                    finished = true
                )
            )
        }
        val persona = response.persona?.toPersona()?.copy(onboardingCompleted = true)
            ?: prefs.personaFlow.first().copy(nickname = nickname, onboardingCompleted = true)
        prefs.savePersona(persona)
        response.persona?.toFilters()?.let { prefs.saveFilters(it) }
        prefs.clearDailyBatch()
        prefs.clearDailyShown()
        return persona
    }

    override suspend fun resetOnboardingForRefresh() {
        val current = prefs.personaFlow.first()
        prefs.savePersona(current.copy(onboardingCompleted = false))
    }

    override suspend fun getDailyRecommendations(forceRefresh: Boolean): List<RecommendationCard> {
        val response = remoteCall {
            api().dailyMatches(bearer(), refresh = forceRefresh)
        }
        val cards = response.items.map { it.toCard() }
        if (cards.isEmpty() || response.exhausted) {
            prefs.markDailyExhausted(true)
        } else {
            prefs.markDailyExhausted(false)
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                .format(java.util.Date())
            prefs.saveDailyBatch(today, cards.map { it.profile.id })
            prefs.appendDailyShown(today, cards.map { it.profile.id })
        }
        // Cache peer identity lightly via swipe exclusion handled server-side
        return if (response.exhausted) emptyList() else cards
    }

    override suspend fun refreshDailyBatch(): List<RecommendationCard> =
        getDailyRecommendations(forceRefresh = true)

    override suspend fun swipe(card: RecommendationCard, like: Boolean): SwipeResult {
        val action = if (like) "like" else "skip"
        val response = remoteCall {
            api().matchAction(bearer(), card.profile.id, MatchActionRequest(action))
        }
        db.swipeDao().upsert(
            SwipeEntity(
                peerId = card.profile.id,
                liked = like,
                createdAt = System.currentTimeMillis()
            )
        )
        if (response.mutualMatch) {
            val session = MatchSession(
                matchId = response.conversationId ?: "c_${card.profile.id}",
                peerId = card.profile.id,
                peerNickname = response.peer?.nickname ?: card.profile.nickname,
                peerAge = response.peer?.age ?: card.profile.age,
                peerCity = response.peer?.city ?: card.profile.city,
                peerAvatarUrl = response.peer?.avatarUrl ?: card.profile.avatarUrl,
                icebreaker = response.icebreaker ?: card.icebreaker,
                matchReason = response.matchReason ?: card.matchReason,
                createdAt = System.currentTimeMillis(),
                lastMessagePreview = response.icebreaker ?: card.icebreaker,
                lastMessageAt = System.currentTimeMillis()
            )
            db.matchDao().upsert(session.toEntity())
            refreshConversationsCache()
            return SwipeResult.MutualMatch(session)
        }
        return if (like) SwipeResult.LikedWaiting else SwipeResult.Skipped
    }

    override suspend fun sendMessage(matchId: String, text: String): ChatMessage {
        ensureRealtimeConnected()
        val sentViaWs = runCatching {
            val payload = moshi.adapter(WsEnvelope::class.java).toJson(
                WsEnvelope(
                    type = "chat.message",
                    conversationId = matchId,
                    content = text
                )
            )
            ws.send(payload)
        }.getOrDefault(false)

        val dto = if (sentViaWs) {
            // Optimistic local insert; server will ack / echo. Also persist via REST for reliability.
            remoteCall {
                api().sendMessage(bearer(), matchId, SendMessageRequest(text))
            }
        } else {
            remoteCall {
                api().sendMessage(bearer(), matchId, SendMessageRequest(text))
            }
        }
        val me = prefs.onlineSettingsFlow.first().userId
        val message = dto.toChatMessage(matchId, me)
        db.messageDao().insert(message.toEntity())
        db.matchDao().updatePreview(matchId, message.previewText(), message.createdAt)
        return message
    }

    override suspend fun sendImageMessage(matchId: String, bytes: ByteArray, mimeType: String): ChatMessage {
        ensureRealtimeConnected()
        val type = mimeType.ifBlank { "image/jpeg" }.toMediaTypeOrNull()
        val body = bytes.toRequestBody(type)
        val part = MultipartBody.Part.createFormData("file", "chat.${imageExt(mimeType)}", body)
        val dto = remoteCall { api().uploadChatImage(bearer(), matchId, part) }
        val me = prefs.onlineSettingsFlow.first().userId
        val message = dto.toChatMessage(matchId, me)
        db.messageDao().insert(message.toEntity())
        db.matchDao().updatePreview(matchId, message.previewText(), message.createdAt)
        return message
    }

    override suspend fun blockMatch(matchId: String) {
        val match = db.matchDao().getById(matchId) ?: return
        val peerId = match.peerId.toLongOrNull()
            ?: throw IllegalStateException("无效的用户编号")
        remoteCall {
            api().block(bearer(), SafetyRequest(targetUserId = peerId))
        }
        db.matchDao().block(matchId)
    }

    override suspend fun reportMatch(matchId: String) {
        val match = db.matchDao().getById(matchId) ?: return
        val peerId = match.peerId.toLongOrNull()
            ?: throw IllegalStateException("无效的用户编号")
        remoteCall {
            api().report(bearer(), SafetyRequest(targetUserId = peerId, reason = "用户举报"))
        }
        db.matchDao().report(matchId)
    }

    override suspend fun register(credentials: AuthCredentials): Result<OnlineSettings> = runCatching {
        val current = prefs.onlineSettingsFlow.first()
        val token = remoteCall {
            api().register(
                RegisterRequest(
                    username = credentials.username,
                    password = credentials.password,
                    phone = credentials.phone.ifBlank { null },
                    nickname = prefs.personaFlow.first().nickname.ifBlank { credentials.username }
                )
            )
        }
        val settings = current.copy(
            accessToken = token.accessToken,
            userId = token.userId,
            username = token.username.ifBlank { credentials.username }
        )
        prefs.saveOnlineSettings(settings)
        syncProfileFromRemote()
        refreshConversationsCache()
        ensureRealtimeConnected()
        settings
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override suspend fun login(credentials: AuthCredentials): Result<OnlineSettings> = runCatching {
        val current = prefs.onlineSettingsFlow.first()
        val token = remoteCall {
            api().login(
                LoginRequest(
                    username = credentials.username.takeIf { it.isNotBlank() },
                    phone = credentials.phone.takeIf { it.isNotBlank() },
                    password = credentials.password
                )
            )
        }
        val settings = current.copy(
            accessToken = token.accessToken,
            userId = token.userId,
            username = token.username.ifBlank { credentials.username }
        )
        prefs.saveOnlineSettings(settings)
        syncProfileFromRemote()
        refreshConversationsCache()
        ensureRealtimeConnected()
        settings
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override suspend fun sendSmsCode(phone: String): Result<String?> = runCatching {
        val response = remoteCall { api().sendSms(SmsSendRequest(phone.trim())) }
        response.devCode
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override suspend fun loginWithSms(phone: String, code: String): Result<OnlineSettings> = runCatching {
        val current = prefs.onlineSettingsFlow.first()
        val token = remoteCall {
            api().smsLogin(SmsLoginRequest(phone = phone.trim(), code = code.trim()))
        }
        val settings = current.copy(
            accessToken = token.accessToken,
            userId = token.userId,
            username = token.username.ifBlank { phone.trim() }
        )
        prefs.saveOnlineSettings(settings)
        syncProfileFromRemote()
        refreshConversationsCache()
        ensureRealtimeConnected()
        settings
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override suspend fun logout() {
        disconnectRealtime()
        prefs.clearAuthSession()
    }

    override suspend fun deleteAccount(): Result<Unit> = runCatching {
        remoteCall { api().deleteAccount(bearer()) }
        disconnectRealtime()
        db.messageDao().clearAll()
        db.matchDao().clearAll()
        db.swipeDao().clearAll()
        prefs.clearAllLocalData()
        appContext?.let { ctx ->
            listOf("avatars", "photos", "chat").forEach { name ->
                java.io.File(ctx.filesDir, name).deleteRecursively()
            }
        }
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override suspend fun syncProfileFromRemote(): Result<UserPersona> = runCatching {
        val profile = remoteCall { api().getProfile(bearer()) }
        val persona = profile.toPersona()
        prefs.savePersona(persona)
        prefs.saveFilters(profile.toFilters())
        persona
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(ApiClientFactory.chineseNetworkError(it), it)) }
    )

    override fun ensureRealtimeConnected() {
        scope.launch {
            val settings = prefs.onlineSettingsFlow.first()
            if (!settings.canUseOnline) return@launch
            val httpBase = settings.backendBaseUrl.trim().trimEnd('/')
            val wsBase = when {
                httpBase.startsWith("https://") -> "wss://" + httpBase.removePrefix("https://")
                httpBase.startsWith("http://") -> "ws://" + httpBase.removePrefix("http://")
                else -> "ws://$httpBase"
            }
            ws.connect("$wsBase/ws/chat?token=${settings.accessToken}")
        }
    }

    override fun disconnectRealtime() {
        ws.disconnect()
    }

    override suspend fun resetSwipesForDemo() {
        // Online mode: clearing local swipe cache only; server owns daily quota.
        db.swipeDao().clearAll()
        prefs.clearDailyBatch()
        prefs.clearDailyShown()
    }

    private suspend fun refreshConversationsCache() {
        val list = remoteCall { api().conversations(bearer()) }
        list.forEach { c ->
            db.matchDao().upsert(
                MatchEntity(
                    matchId = c.id,
                    peerId = c.peerId,
                    peerNickname = c.peerNickname,
                    peerAge = c.peerAge,
                    peerCity = c.peerCity,
                    peerAvatarUrl = c.peerAvatarUrl,
                    icebreaker = c.icebreaker,
                    matchReason = c.matchReason,
                    createdAt = c.createdAt,
                    blocked = c.blocked,
                    reported = c.reported,
                    lastMessagePreview = c.lastMessagePreview,
                    lastMessageAt = c.lastMessageAt,
                    unreadCount = c.unreadCount
                )
            )
            runCatching {
                val msgs = api().messages(bearer(), c.id)
                msgs.items.forEach { m ->
                    val me = prefs.onlineSettingsFlow.first().userId
                    db.messageDao().insert(m.toChatMessage(c.id, me).toEntity())
                }
            }
        }
    }

    private suspend fun persistIncoming(envelope: WsEnvelope) {
        when (envelope.type) {
            "new_match", "match" -> {
                val conversationId = envelope.conversationId ?: envelope.conversation?.id ?: return
                val c = envelope.conversation
                if (c != null) {
                    db.matchDao().upsert(
                        MatchEntity(
                            matchId = c.id,
                            peerId = c.peerId,
                            peerNickname = c.peerNickname,
                            peerAge = c.peerAge,
                            peerCity = c.peerCity,
                            peerAvatarUrl = c.peerAvatarUrl,
                            icebreaker = c.icebreaker,
                            matchReason = c.matchReason,
                            createdAt = c.createdAt,
                            blocked = c.blocked,
                            reported = c.reported,
                            lastMessagePreview = c.lastMessagePreview.ifBlank { c.icebreaker },
                            lastMessageAt = c.lastMessageAt.takeIf { it > 0 } ?: c.createdAt,
                            unreadCount = c.unreadCount
                        )
                    )
                } else {
                    runCatching { refreshConversationsCache() }
                }
                maybeNotifyMatch(c?.peerNickname.orEmpty(), conversationId)
            }
            "new_message", "message", "chat.message" -> {
                val conversationId = envelope.conversationId ?: return
                val messageType = envelope.messageType?.ifBlank { null } ?: "text"
                val content = envelope.content?.takeIf { it.isNotBlank() }
                    ?: if (messageType == "image") IMAGE_PREVIEW else return
                val me = prefs.onlineSettingsFlow.first().userId
                val fromPeer = envelope.senderId != null && envelope.senderId != me
                val id = envelope.messageId ?: MatchStateMachine.newMessageId()
                val createdAt = envelope.createdAt ?: System.currentTimeMillis()
                val preview = if (messageType == "image") IMAGE_PREVIEW else content
                db.messageDao().insert(
                    MessageEntity(
                        id = id,
                        matchId = conversationId,
                        senderIsMe = envelope.senderId == me,
                        content = content,
                        createdAt = createdAt,
                        messageType = messageType,
                        imageUrl = envelope.imageUrl
                    )
                )
                val open = ActiveChatTracker.openMatchId == conversationId
                if (fromPeer && !open) {
                    db.matchDao().updatePreviewAndBumpUnread(conversationId, preview, createdAt, delta = 1)
                    maybeNotifyMessage(conversationId, preview)
                } else {
                    db.matchDao().updatePreview(conversationId, preview, createdAt)
                    if (open) db.matchDao().clearUnread(conversationId)
                }
            }
            else -> Unit
        }
    }

    private suspend fun maybeNotifyMatch(peerNickname: String, conversationId: String) {
        if (!prefs.notificationsEnabledFlow.first()) return
        notifier?.notifyNewMatch(peerNickname, conversationId)
    }

    private suspend fun maybeNotifyMessage(conversationId: String, content: String) {
        if (!prefs.notificationsEnabledFlow.first()) return
        val match = db.matchDao().getById(conversationId)
        notifier?.notifyNewMessage(match?.peerNickname.orEmpty(), content, conversationId)
    }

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

    private fun MessageDto.toChatMessage(matchId: String, me: String): ChatMessage {
        val type = messageType.ifBlank { "text" }
        val text = content.ifBlank { if (type == "image") IMAGE_PREVIEW else content }
        return ChatMessage(
            id = id,
            matchId = matchId,
            senderIsMe = senderIsMe || senderId == me,
            content = text,
            createdAt = createdAt,
            messageType = type,
            imageUrl = imageUrl?.takeIf { it.isNotBlank() }
        )
    }

    private fun ChatMessage.previewText(): String =
        if (messageType == "image") IMAGE_PREVIEW else content

    private fun imageExt(mimeType: String): String = when {
        mimeType.contains("png") -> "png"
        mimeType.contains("webp") -> "webp"
        else -> "jpg"
    }

    companion object {
        private const val IMAGE_PREVIEW = "[图片]"
    }
}
