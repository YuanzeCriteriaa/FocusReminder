package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 「专注」模块计时记录（v2.15.0，DB v21）：与「监控」应用停留表（focus_segment 等）完全独立。
 * - trackType：CHAIN（专注链）/ FREE（每日打卡自由计时）/ MANUAL（手动补录）
 * - mode：POMODORO（番茄钟倒计时）/ STOPWATCH（正计时）/ MANUAL（手动补录）
 * - status：COMPLETED（已完成，计入统计）/ ABANDONED（已放弃，保留记录但不计入统计）
 * - checkinGoalIdsJson：关联的每日打卡项 ID 列表 JSON（如 "[1,2]"），null 表示不计入任何打卡项。
 * - linkedType / linkedId / linkedTitle：可选绑定事项快照（EVENT / TASK / TODO / ASSIGNMENT），不做双向同步。
 */
@Entity(
    tableName = "focus_timer_session",
    indices = [
        Index("startedAt"),
        Index("status")
    ]
)
data class FocusTimerSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chainId: Long? = null,
    val checkinGoalIdsJson: String? = null,
    val trackType: String = TRACK_FREE,
    val mode: String,
    val status: String,
    val label: String? = null,
    val linkedType: String? = null,
    val linkedId: Long? = null,
    val linkedTitle: String? = null,
    val chainIndex: Int? = null,
    val chainBroken: Boolean = false,
    val precedentReason: String? = null,
    val reflection: String? = null,
    val plannedDurationMillis: Long = 0L,
    val actualDurationMillis: Long,
    val startedAt: Long,
    val endedAt: Long,
    val createdAt: Long = System.currentTimeMillis(),
    /** 关联的专注链导图节点 ID（v2.18.0，DB v22，可空，不建额外索引）。 */
    val nodeId: Long? = null
) {
    /** 展示名称优先取绑定事项快照，其次自由标签，最后回退「未分类」。 */
    fun displayTitle(): String =
        linkedTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: label?.trim()?.takeIf { it.isNotEmpty() }
            ?: "未分类"

    companion object {
        const val TRACK_CHAIN = "CHAIN"
        const val TRACK_FREE = "FREE"
        const val TRACK_MANUAL = "MANUAL"

        const val MODE_POMODORO = "POMODORO"
        const val MODE_STOPWATCH = "STOPWATCH"
        const val MODE_MANUAL = "MANUAL"

        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_ABANDONED = "ABANDONED"

        const val LINK_EVENT = "EVENT"
        const val LINK_TASK = "TASK"
        const val LINK_TODO = "TODO"
        const val LINK_ASSIGNMENT = "ASSIGNMENT"
    }
}
