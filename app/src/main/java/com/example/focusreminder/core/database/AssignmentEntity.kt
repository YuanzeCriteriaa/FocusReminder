package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 作业（v2.9.9）：与提醒并列的独立模块。有截止时间，截止前通知栏挂一条
 * 汇总常驻通知；到点未完成撤常驻+弹一次强提醒，作业标「已过期」保留可补勾。
 * externalKey = 外部来源唯一键（Canvas "canvas:<assignment_id>"），重复导入对账用。
 */
@Entity(tableName = "assignment")
data class AssignmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val course: String? = null,
    val dueAt: Long,
    val completedAt: Long? = null,
    val externalKey: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)
