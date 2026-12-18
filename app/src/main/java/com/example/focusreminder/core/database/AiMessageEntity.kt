package com.example.focusreminder.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * AI 全屏对话消息表（v2.13.0）。
 * 提案三态：PENDING / COMMITTED / SUPERSEDED（无提案时 proposalStatus = null）。
 * committedRefsJson 记录已写入业务 ID、目标模块与日期及更新前快照，支撑 10A 事务回滚与「去查看 ›」跳转。
 */
@Entity(
    tableName = "ai_messages",
    indices = [
        Index("session_id"),
        Index("created_at")
    ]
)
data class AiMessageEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    /** USER / ASSISTANT / SYSTEM */
    val role: String,
    /** 自然语言正文（流式阶段逐步刷新，完成后为去除提案信封后的纯展示文本）。 */
    val content: String,
    /** STREAMING / COMPLETED / ERROR / CANCELLED */
    val status: String,
    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,
    /** 序列化的 ProposalEnvelope JSON（单行微调后即时回写此列）。 */
    @ColumnInfo(name = "proposals_json")
    val proposalsJson: String? = null,
    /** PENDING / COMMITTED / SUPERSEDED / null */
    @ColumnInfo(name = "proposal_status")
    val proposalStatus: String? = null,
    /** 序列化的 List<CommittedProposalRef> JSON（支持 10A 方案 A 回滚与跳转）。 */
    @ColumnInfo(name = "committed_refs_json")
    val committedRefsJson: String? = null,
    /** 序列化的用户附图文件名列表 JSON（存 filesDir/ai_images/；无图时 null，v2.14.0）。 */
    @ColumnInfo(name = "image_file_names_json")
    val imageFileNamesJson: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
) {
    companion object {
        const val ROLE_USER = "USER"
        const val ROLE_ASSISTANT = "ASSISTANT"
        const val ROLE_SYSTEM = "SYSTEM"

        const val STATUS_STREAMING = "STREAMING"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_ERROR = "ERROR"
        const val STATUS_CANCELLED = "CANCELLED"

        const val PROPOSAL_PENDING = "PENDING"
        const val PROPOSAL_COMMITTED = "COMMITTED"
        const val PROPOSAL_SUPERSEDED = "SUPERSEDED"
    }
}
