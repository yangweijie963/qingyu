package com.qingyu.app.domain.matching

import com.qingyu.app.domain.model.DemoProfile
import com.qingyu.app.domain.model.MatchSession
import com.qingyu.app.domain.model.RecommendationCard
import java.util.UUID
import kotlin.random.Random

enum class SwipeAction { LIKE, SKIP }

sealed class SwipeResult {
    data object Skipped : SwipeResult()
    data object LikedWaiting : SwipeResult()
    data class MutualMatch(val session: MatchSession) : SwipeResult()
    data object AlreadyHandled : SwipeResult()
}

/**
 * Pure state transitions for like/skip/match/block/report.
 */
object MatchStateMachine {

    fun onSwipe(
        card: RecommendationCard,
        action: SwipeAction,
        alreadyMatchedPeerIds: Set<String>,
        alreadySkippedOrLiked: Set<String>,
        now: Long = System.currentTimeMillis(),
        random: Random = Random.Default
    ): SwipeResult {
        val peerId = card.profile.id
        if (peerId in alreadyMatchedPeerIds || peerId in alreadySkippedOrLiked) {
            return SwipeResult.AlreadyHandled
        }
        return when (action) {
            SwipeAction.SKIP -> SwipeResult.Skipped
            SwipeAction.LIKE -> {
                val mutual = random.nextFloat() < card.profile.mutualLikeChance
                if (mutual) {
                    SwipeResult.MutualMatch(
                        createMatchSession(card.profile, card.icebreaker, card.matchReason, now)
                    )
                } else {
                    SwipeResult.LikedWaiting
                }
            }
        }
    }

    fun createMatchSession(
        profile: DemoProfile,
        icebreaker: String,
        matchReason: String,
        now: Long = System.currentTimeMillis()
    ): MatchSession = MatchSession(
        matchId = "m_${profile.id}_${now}",
        peerId = profile.id,
        peerNickname = profile.nickname,
        peerAge = profile.age,
        peerCity = profile.city,
        peerAvatarUrl = profile.avatarUrl,
        icebreaker = icebreaker,
        matchReason = matchReason,
        createdAt = now,
        lastMessagePreview = icebreaker,
        lastMessageAt = now
    )

    fun block(session: MatchSession): MatchSession =
        session.copy(blocked = true)

    fun report(session: MatchSession): MatchSession =
        session.copy(reported = true, blocked = true)

    fun visibleInMessages(sessions: List<MatchSession>): List<MatchSession> =
        sessions.filter { !it.blocked }
            .sortedByDescending { maxOf(it.lastMessageAt, it.createdAt) }

    fun appendOutgoingPreview(session: MatchSession, text: String, now: Long): MatchSession =
        session.copy(lastMessagePreview = text, lastMessageAt = now)

    fun newMessageId(): String = "msg_${UUID.randomUUID()}"
}
