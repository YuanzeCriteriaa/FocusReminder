package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 专注链实体（v2.15.0，DB v21）：
 * 维护跨天不归零的主链计数与预约链计数；首版默认预置 1 条，表结构天然兼容 v2.16.0 多链与储君继承。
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
    val updatedAt: Long = 0L
) {
    companion object {
        const val TIER_NORMAL = "NORMAL"
        const val TIER_ELITE = "ELITE"
    }
}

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
