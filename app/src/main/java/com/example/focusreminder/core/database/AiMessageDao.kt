package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AiMessageDao {

    @Query("SELECT * FROM ai_messages WHERE session_id = :sessionId ORDER BY created_at ASC")
    fun observeBySession(sessionId: String): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE session_id = :sessionId ORDER BY created_at ASC")
    suspend fun loadBySession(sessionId: String): List<AiMessageEntity>

    @Query("SELECT * FROM ai_messages WHERE id = :messageId LIMIT 1")
    suspend fun findById(messageId: String): AiMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: AiMessageEntity)

    @Query(
        """
        UPDATE ai_messages
        SET content = :content,
            updated_at = :updatedAt
        WHERE id = :messageId
        """
    )
    suspend fun updateStreamingContent(
        messageId: String,
        content: String,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_messages
        SET content = :content,
            status = :status,
            error_message = :errorMessage,
            proposals_json = :proposalsJson,
            proposal_status = :proposalStatus,
            updated_at = :updatedAt
        WHERE id = :messageId
        """
    )
    suspend fun finalizeMessage(
        messageId: String,
        content: String,
        status: String,
        errorMessage: String?,
        proposalsJson: String?,
        proposalStatus: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_messages
        SET proposals_json = :proposalsJson,
            updated_at = :updatedAt
        WHERE id = :messageId
        """
    )
    suspend fun updateProposalsJson(
        messageId: String,
        proposalsJson: String,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_messages
        SET proposal_status = :proposalStatus,
            committed_refs_json = :committedRefsJson,
            updated_at = :updatedAt
        WHERE id = :messageId
        """
    )
    suspend fun updateProposalCommitState(
        messageId: String,
        proposalStatus: String,
        committedRefsJson: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE ai_messages
        SET proposal_status = 'SUPERSEDED',
            updated_at = :updatedAt
        WHERE session_id = :sessionId
          AND id != :excludeMessageId
          AND proposal_status = 'PENDING'
        """
    )
    suspend fun supersedePendingMessages(
        sessionId: String,
        excludeMessageId: String,
        updatedAt: Long
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM ai_messages
        WHERE session_id = :sessionId
          AND proposal_status = 'PENDING'
        """
    )
    suspend fun countPendingProposals(sessionId: String): Int

    @Query(
        """
        UPDATE ai_messages
        SET status = 'ERROR',
            error_message = :errorMessage,
            updated_at = :updatedAt
        WHERE status = 'STREAMING'
        """
    )
    suspend fun markZombieStreamingMessagesAsInterrupted(
        errorMessage: String,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM ai_messages WHERE session_id = :sessionId")
    suspend fun deleteBySession(sessionId: String)

    @Query("SELECT COUNT(*) FROM ai_messages")
    suspend fun count(): Int
}
