package com.qingyu.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MatchDao {
    @Query("SELECT * FROM matches ORDER BY lastMessageAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<MatchEntity>>

    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    fun observeById(matchId: String): Flow<MatchEntity?>

    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    suspend fun getById(matchId: String): MatchEntity?

    @Query("SELECT peerId FROM matches")
    suspend fun allPeerIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MatchEntity)

    @Update
    suspend fun update(entity: MatchEntity)

    @Query("UPDATE matches SET blocked = 1 WHERE matchId = :matchId")
    suspend fun block(matchId: String)

    @Query("UPDATE matches SET reported = 1, blocked = 1 WHERE matchId = :matchId")
    suspend fun report(matchId: String)

    @Query(
        "UPDATE matches SET lastMessagePreview = :preview, lastMessageAt = :at WHERE matchId = :matchId"
    )
    suspend fun updatePreview(matchId: String, preview: String, at: Long)

    @Query(
        "UPDATE matches SET lastMessagePreview = :preview, lastMessageAt = :at, unreadCount = unreadCount + :delta WHERE matchId = :matchId"
    )
    suspend fun updatePreviewAndBumpUnread(matchId: String, preview: String, at: Long, delta: Int)

    @Query("UPDATE matches SET unreadCount = :count WHERE matchId = :matchId")
    suspend fun setUnread(matchId: String, count: Int)

    @Query("UPDATE matches SET unreadCount = 0 WHERE matchId = :matchId")
    suspend fun clearUnread(matchId: String)

    @Query("DELETE FROM matches")
    suspend fun clearAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE matchId = :matchId ORDER BY createdAt ASC")
    fun observeMessages(matchId: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE matchId = :matchId")
    suspend fun deleteForMatch(matchId: String)

    @Query("DELETE FROM messages")
    suspend fun clearAll()
}

@Dao
interface SwipeDao {
    @Query("SELECT peerId FROM swipes")
    suspend fun allPeerIds(): List<String>

    @Query("SELECT peerId FROM swipes WHERE liked = 1")
    suspend fun likedPeerIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SwipeEntity)

    @Query("DELETE FROM swipes")
    suspend fun clearAll()
}
