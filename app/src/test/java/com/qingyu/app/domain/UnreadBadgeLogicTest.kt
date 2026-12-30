package com.qingyu.app.domain

import com.google.common.truth.Truth.assertThat
import com.qingyu.app.domain.model.MatchSession
import org.junit.Test

class UnreadBadgeLogicTest {
    @Test
    fun totalUnread_sumsVisibleMatches() {
        val matches = listOf(
            MatchSession(
                matchId = "1", peerId = "a", peerNickname = "阿青", peerAge = 26, peerCity = "杭州",
                icebreaker = "", matchReason = "", createdAt = 1L, unreadCount = 2
            ),
            MatchSession(
                matchId = "2", peerId = "b", peerNickname = "小遇", peerAge = 24, peerCity = "上海",
                icebreaker = "", matchReason = "", createdAt = 2L, unreadCount = 3, blocked = true
            ),
            MatchSession(
                matchId = "3", peerId = "c", peerNickname = "同行", peerAge = 28, peerCity = "成都",
                icebreaker = "", matchReason = "", createdAt = 3L, unreadCount = 1
            )
        )
        val visible = matches.filterNot { it.blocked }
        assertThat(visible.sumOf { it.unreadCount }).isEqualTo(3)
    }
}
