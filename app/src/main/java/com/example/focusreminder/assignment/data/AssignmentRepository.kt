package com.example.focusreminder.assignment.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.example.focusreminder.assignment.notify.AssignmentNotification
import com.example.focusreminder.assignment.notify.AssignmentReceiver
import com.example.focusreminder.core.database.AssignmentDao
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import kotlinx.coroutines.flow.Flow

/**
 * 作业仓库（v2.9.9）：CRUD + 汇总常驻通知 + 截止闹钟生命周期。
 * 每次写操作后刷新汇总常驻；未完成作业在截止时刻排精确闹钟（到点撤常驻+弹一次强提醒）。
 * v2.9.11：汇总常驻改为作业+截止双源，taskSummaryLoader 提供勾选「进常驻汇总」的截止。
 */
class AssignmentRepository(
    private val context: Context,
    private val dao: AssignmentDao,
    private val taskSummaryLoader: suspend () -> List<CalendarTaskEntity> = { emptyList() }
) {

    fun observeUnfinished(): Flow<List<AssignmentEntity>> = dao.observeUnfinished()

    fun observeAll(): Flow<List<AssignmentEntity>> = dao.observeAll()

    suspend fun find(id: Long): AssignmentEntity? = dao.findById(id)

    suspend fun loadUnfinished(): List<AssignmentEntity> =
        dao.loadAll().filter { it.completedAt == null }

    /** 全量（含已完成）：导入对账用，保证已完成作业的完成状态不被重置。 */
    suspend fun loadAllWithCompleted(): List<AssignmentEntity> = dao.loadAll()

    suspend fun save(assignment: AssignmentEntity): Long {
        val now = System.currentTimeMillis()
        val id = dao.upsert(
            assignment.copy(
                updatedAt = now,
                createdAt = if (assignment.createdAt == 0L) now else assignment.createdAt
            )
        )
        val savedId = if (id > 0L) id else assignment.id
        rescheduleAlarm(savedId)
        refreshSummary()
        return savedId
    }

    suspend fun complete(id: Long) {
        dao.setCompleted(id, System.currentTimeMillis(), System.currentTimeMillis())
        cancelAlarm(id)
        AssignmentNotification.cancelDueAlert(context, id)
        refreshSummary()
    }

    /** 撤销完成（误勾恢复）：未过期则重新排截止闹钟并回到汇总常驻。 */
    suspend fun undoComplete(id: Long) {
        dao.setCompleted(id, null, System.currentTimeMillis())
        rescheduleAlarm(id)
        refreshSummary()
    }

    suspend fun delete(id: Long) {
        cancelAlarm(id)
        AssignmentNotification.cancelDueAlert(context, id)
        dao.delete(id)
        refreshSummary()
    }

    /** 重算并刷新汇总常驻通知（划掉重发、导入落库、启动兜底、截止写路径共用）。 */
    suspend fun refreshSummary() {
        val model = AssignmentLogic.buildSummary(
            dao.loadAll(), taskSummaryLoader(), System.currentTimeMillis()
        )
        AssignmentNotification.refreshSummary(context, model)
    }

    /** 启动/BOOT 兜底：重排未完成作业的截止闹钟 + 重建汇总常驻。 */
    suspend fun rescheduleAll() {
        dao.loadAll().filter { it.completedAt == null }.forEach { rescheduleAlarm(it.id) }
        refreshSummary()
    }

    private suspend fun rescheduleAlarm(id: Long) {
        cancelAlarm(id)
        val assignment = dao.findById(id) ?: return
        if (assignment.completedAt != null) return
        if (assignment.dueAt <= System.currentTimeMillis()) return // 已过期的只保留在列表，不再排闹钟
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    assignment.dueAt,
                    AssignmentReceiver.duePendingIntent(context, id)
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    assignment.dueAt,
                    AssignmentReceiver.duePendingIntent(context, id)
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                assignment.dueAt,
                AssignmentReceiver.duePendingIntent(context, id)
            )
        }
    }

    private fun cancelAlarm(id: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(AssignmentReceiver.duePendingIntent(context, id))
    }
}
