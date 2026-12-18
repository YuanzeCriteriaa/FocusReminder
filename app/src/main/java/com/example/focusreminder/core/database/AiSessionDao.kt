package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AiSessionDao {

    @Query("SELECT * FROM ai_sessions ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<AiSessionEntity>>

    @Query("SELECT * FROM ai_sessions WHERE id = :sessionId LIMIT 1")
    fun observeById(sessionId: String): Flow<AiSessionEntity?>

    @Query("SELECT * FROM ai_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun findById(sessionId: String): AiSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: AiSessionEntity)

    @Query(
        """
        UPDATE ai_sessions
        SET context_module = :contextModule,
            reference_date = :referenceDate,
            updated_at = :updatedAt
        WHERE id = :sessionId
        """
    )
    suspend fun updateContext(
        sessionId: String,
        contextModule: String?,
        referenceDate: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_sessions
        SET is_streaming = :isStreaming,
            updated_at = :updatedAt
        WHERE id = :sessionId
        """
    )
    suspend fun updateStreamingState(
        sessionId: String,
        isStreaming: Boolean,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_sessions
        SET has_pending_proposals = :hasPending,
            updated_at = :updatedAt
        WHERE id = :sessionId
        """
    )
    suspend fun updatePendingFlag(
        sessionId: String,
        hasPending: Boolean,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_sessions
        SET is_streaming = 0,
            updated_at = :updatedAt
        WHERE is_streaming = 1
        """
    )
    suspend fun clearAllStreamingFlags(updatedAt: Long): Int

    @Query("DELETE FROM ai_sessions WHERE id = :sessionId")
    suspend fun deleteById(sessionId: String)

    @Query("SELECT COUNT(*) FROM ai_sessions")
    suspend fun count(): Int
}
