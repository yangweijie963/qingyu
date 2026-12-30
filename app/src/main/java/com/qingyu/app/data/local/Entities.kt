package com.qingyu.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "matches")
data class MatchEntity(
    @PrimaryKey val matchId: String,
    val peerId: String,
    val peerNickname: String,
    val peerAge: Int,
    val peerCity: String,
    val peerAvatarUrl: String? = null,
    val icebreaker: String,
    val matchReason: String,
    val createdAt: Long,
    val blocked: Boolean = false,
    val reported: Boolean = false,
    val lastMessagePreview: String = "",
    val lastMessageAt: Long = 0L,
    val unreadCount: Int = 0
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val matchId: String,
    val senderIsMe: Boolean,
    val content: String,
    val createdAt: Long,
    val messageType: String = "text",
    val imageUrl: String? = null
)

@Entity(tableName = "swipes")
data class SwipeEntity(
    @PrimaryKey val peerId: String,
    val liked: Boolean,
    val createdAt: Long
)
