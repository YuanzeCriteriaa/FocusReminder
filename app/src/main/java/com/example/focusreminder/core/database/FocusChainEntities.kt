package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 专注链实体（v2.15.0，DB v21；v2.18.0，DB v22 扩展为单活跃链任务树）：
 * 同时只允许 1 条 status=ACTIVE 的活跃链，结链完成或放弃后归档。
 */
@Entity(tableName = "focus_chain")
data class FocusChainEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String = "主专注链",
    val tier: String = TIER_NORMAL,
    val cue: String? = null,
    val defaultMode: String = FocusTimerSessionEntity.MODE_POMODORO,
    val defaultDurationMinutes: Int = 25,
    /** 完成本专注链后计入的每日打卡项 ID 列表 JSON，默认 null（全不选）。 */
    val checkinGoalIdsJson: String? = null,
    val mainCount: Int = 0,
    val mainMax: Int = 0,
    val auxCount: Int = 0,
    val auxMax: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val status: String = STATUS_ACTIVE,
    val archivedAt: Long? = null,
    val selectedNodeId: Long? = null,
    /** 是否启用「下必为例」严格纪律约束（v2.18.0 默认关，仅约束单节，不清空已完成节点）。 */
    val strictDisciplineEnabled: Boolean = false
) {
    val isActive: Boolean get() = status == STATUS_ACTIVE

    companion object {
        const val TIER_NORMAL = "NORMAL"
        const val TIER_ELITE = "ELITE"

        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_ABANDONED = "ABANDONED"
    }
}

/**
 * 专注链导图节点实体（v2.18.0，DB v22）：
 * - parentId == null 表示根节点；业务层限制最大深度为 4 层（含根）。
 * - checklistJson 存储末端叶子步骤清单 JSON（id / text / done / sortOrder）；
 *   若已含步骤的叶子再拆子节点，原清单保留在父节点中只读展示。
 */
@Entity(
    tableName = "focus_chain_node",
    indices = [Index("chainId")]
)
data class FocusChainNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chainId: Long,
    val parentId: Long? = null,
    val title: String,
    val sortOrder: Int = 0,
    val completedAt: Long? = null,
    val checklistJson: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

/**
 * 专注链「下必为例」判例实体（v2.15.0，DB v21）。
 * - scope：MAIN（主链中断/暂停超时）/ AUX（预约链超时/取消）
 */
@Entity(
    tableName = "focus_chain_precedent",
    indices = [Index("chainId")]
)
data class FocusChainPrecedentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chainId: Long,
    val scope: String,
    val reason: String,
    val useCount: Int = 1,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    companion object {
        const val SCOPE_MAIN = "MAIN"
        const val SCOPE_AUX = "AUX"
    }
}

/**
 * 每日打卡项实体（v2.15.0，DB v21）：多邻国式按自然日连续计数目标。
 */
@Entity(tableName = "focus_checkin_goal")
data class FocusCheckinGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val dailyTargetMinutes: Int = 15,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)
