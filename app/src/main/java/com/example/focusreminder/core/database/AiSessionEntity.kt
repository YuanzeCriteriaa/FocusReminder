package com.example.focusreminder.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * AI 全屏对话会话表（v2.13.0）。
 * 空会话不入库（6B）：仅在用户发送首条消息时才落库。
 */
@Entity(
    tableName = "ai_sessions",
    indices = [
        Index("updated_at")
    ]
)
data class AiSessionEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    /** 当前会话关联模块（如 BOOKKEEPING / CALENDAR / MONITOR 等，用户取消胶囊后为 null）。 */
    @ColumnInfo(name = "context_module")
    val contextModule: String? = null,
    /** 参考日期（ISO_LOCAL_DATE，如 2026-12-17；可经上下文胶囊原地切换）。 */
    @ColumnInfo(name = "reference_date")
    val referenceDate: String? = null,
    /** 历史抽屉琥珀色角标：该会话是否存在未确认（PENDING）的提案卡片。 */
    @ColumnInfo(name = "has_pending_proposals")
    val hasPendingProposals: Boolean = false,
    /** 是否正在应用级后台流式生成（启动时用于清理进程被杀残留的僵尸态）。 */
    @ColumnInfo(name = "is_streaming")
    val isStreaming: Boolean = false,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
