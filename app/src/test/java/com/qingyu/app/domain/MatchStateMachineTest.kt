package com.qingyu.app.domain

import com.google.common.truth.Truth.assertThat
import com.qingyu.app.data.demo.DemoProfiles
import com.qingyu.app.domain.matching.MatchStateMachine
import com.qingyu.app.domain.matching.SwipeAction
import com.qingyu.app.domain.matching.SwipeResult
import com.qingyu.app.domain.model.RecommendationCard
import org.junit.Test
import kotlin.random.Random

class MatchStateMachineTest {

    private val card = RecommendationCard(
        profile = DemoProfiles.byId("p01")!!.copy(mutualLikeChance = 1f),
        matchScore = 80f,
        matchReason = "同频理由",
        icebreaker = "破冰话题"
    )

    @Test
    fun skip_marksSkipped() {
        val result = MatchStateMachine.onSwipe(
            card = card,
            action = SwipeAction.SKIP,
            alreadyMatchedPeerIds = emptySet(),
            alreadySkippedOrLiked = emptySet()
        )
        assertThat(result).isEqualTo(SwipeResult.Skipped)
    }

    @Test
    fun like_withGuaranteedMutual_createsMatch() {
        val result = MatchStateMachine.onSwipe(
            card = card,
            action = SwipeAction.LIKE,
            alreadyMatchedPeerIds = emptySet(),
            alreadySkippedOrLiked = emptySet(),
            random = Random(0)
        )
        assertThat(result).isInstanceOf(SwipeResult.MutualMatch::class.java)
        val match = (result as SwipeResult.MutualMatch).session
        assertThat(match.peerId).isEqualTo("p01")
        assertThat(match.peerNickname).isEqualTo(card.profile.nickname)
        assertThat(match.icebreaker).isEqualTo("破冰话题")
        assertThat(match.blocked).isFalse()
    }

    @Test
    fun like_withZeroChance_waits() {
        val low = card.copy(profile = card.profile.copy(mutualLikeChance = 0f))
        val result = MatchStateMachine.onSwipe(
            card = low,
            action = SwipeAction.LIKE,
            alreadyMatchedPeerIds = emptySet(),
            alreadySkippedOrLiked = emptySet(),
            random = Random(42)
        )
        assertThat(result).isEqualTo(SwipeResult.LikedWaiting)
    }

    @Test
    fun alreadyHandled_whenMatchedOrSwiped() {
        val r1 = MatchStateMachine.onSwipe(
            card, SwipeAction.LIKE,
            alreadyMatchedPeerIds = setOf("p01"),
            alreadySkippedOrLiked = emptySet()
        )
        assertThat(r1).isEqualTo(SwipeResult.AlreadyHandled)

        val r2 = MatchStateMachine.onSwipe(
            card, SwipeAction.SKIP,
            alreadyMatchedPeerIds = emptySet(),
            alreadySkippedOrLiked = setOf("p01")
        )
        assertThat(r2).isEqualTo(SwipeResult.AlreadyHandled)
    }

    @Test
    fun blockAndReport_updateFlags() {
        val session = MatchStateMachine.createMatchSession(
            profile = card.profile,
            icebreaker = "hi",
            matchReason = "reason",
            now = 1000L
        )
        val blocked = MatchStateMachine.block(session)
        assertThat(blocked.blocked).isTrue()
        assertThat(blocked.reported).isFalse()

        val reported = MatchStateMachine.report(session)
        assertThat(reported.reported).isTrue()
        assertThat(reported.blocked).isTrue()
    }

    @Test
    fun visibleInMessages_hidesBlockedAndSorts() {
        val a = MatchStateMachine.createMatchSession(card.profile, "a", "r", now = 1)
            .copy(matchId = "m1", lastMessageAt = 10)
        val b = MatchStateMachine.createMatchSession(
            DemoProfiles.byId("p02")!!, "b", "r", now = 2
        ).copy(matchId = "m2", lastMessageAt = 20, blocked = true)
        val c = MatchStateMachine.createMatchSession(
            DemoProfiles.byId("p03")!!, "c", "r", now = 3
        ).copy(matchId = "m3", lastMessageAt = 30)

        val visible = MatchStateMachine.visibleInMessages(listOf(a, b, c))
        assertThat(visible.map { it.matchId }).containsExactly("m3", "m1").inOrder()
    }

    @Test
    fun appendOutgoingPreview_updatesSession() {
        val session = MatchStateMachine.createMatchSession(card.profile, "ice", "r", now = 1)
        val updated = MatchStateMachine.appendOutgoingPreview(session, "你好", 99)
        assertThat(updated.lastMessagePreview).isEqualTo("你好")
        assertThat(updated.lastMessageAt).isEqualTo(99)
    }
}
