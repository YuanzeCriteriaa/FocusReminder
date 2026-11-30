package com.example.focusreminder.todo.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.focusreminder.core.database.TodoDao
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.notification.QuietHours
import com.example.focusreminder.core.strongreminder.StrongReminderConfig
import com.example.focusreminder.todo.notify.TodoNotification
import com.example.focusreminder.todo.notify.TodoReceiver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/**
 * 待办仓库：CRUD + 通知/闹钟生命周期管理。
 * 完成/删除/停用都会撤除通知与闹钟；保存后立即按策略调度。
 */
class TodoRepository(
    private val context: Context,
    private val dao: TodoDao
) {

    fun observeActive(): Flow<List<TodoEntity>> = dao.observeActive()

    fun observeDisabled(): Flow<List<TodoEntity>> = dao.observeDisabled()

    /** 已完成待办：供待办总览展示，一直保留直到用户手动清空。 */
    fun observeCompleted(): Flow<List<TodoEntity>> = dao.observeCompleted()

    suspend fun find(id: Long): TodoEntity? = dao.findById(id)

    suspend fun loadAll(): List<TodoEntity> = dao.loadAll()

    /** v2.9.14 按名管理：定点改单条待办的强提醒开关/底色，改后重排。 */
    suspend fun setStrongReminder(id: Long, enabled: Boolean, colorHex: String?) {
        val existing = dao.findById(id) ?: return
        save(existing.copy(strongReminderEnabled = enabled, strongReminderColor = colorHex))
    }

    suspend fun save(todo: TodoEntity): Long {
        val id = dao.upsert(todo.copy(createdAt = if (todo.createdAt == 0L) System.currentTimeMillis() else todo.createdAt))
        val saved = todo.copy(id = if (id > 0L) id else todo.id)
        reschedule(saved)
        return saved.id
    }

    suspend fun complete(id: Long) {
        dao.setCompleted(id, System.currentTimeMillis())
        cancelRuntime(id)
    }

    /** 撤销完成：恢复为待完成并按策略重新调度（时间点已过的待办不会再触发）。 */
    suspend fun undoComplete(id: Long) {
        dao.setCompleted(id, null)
        dao.findById(id)?.let { reschedule(it) }
    }

    /** 清空全部已完成待办（不涉及待完成/已停用）。 */
    suspend fun clearCompleted() {
        dao.clearCompleted()
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        dao.setEnabled(id, enabled)
        if (!enabled) cancelRuntime(id) else dao.findById(id)?.let { reschedule(it) }
    }

    suspend fun delete(id: Long) {
        cancelRuntime(id)
        dao.delete(id)
    }

    /** APP 启动时重排所有未完成待办的闹钟与常驻通知。 */
    suspend fun rescheduleAll() {
        dao.loadActive().forEach { reschedule(it) }
    }

    /**
     * 恢复备份后清理已消失待办的残留闹钟/通知：
     * restore 直写表绕过 delete 的 cancelRuntime，被覆盖删除的待办旧闹钟会变僵尸。
     * 传恢复前本机的全部待办 ID，对恢复后已不存在的逐个撤除。
     */
    suspend fun cancelRuntimeForMissing(oldIds: Collection<Long>) {
        oldIds.forEach { id ->
            if (dao.findById(id) == null) cancelRuntime(id)
        }
    }

    fun cancelAlarm(id: Long) {
        TodoScheduler.cancel(context, id)
    }

    private suspend fun reschedule(todo: TodoEntity) {
        cancelRuntime(todo.id)
        if (!todo.enabled || todo.completedAt != null) return
        val now = System.currentTimeMillis()
        when (todo.strategy) {
            TodoEntity.STRATEGY_WINDOW -> {
                // 窗口开始（或窗口内补发）常驻通知，结束时刻安排撤除。
                val end = todo.endAt
                if (end != null && end <= now) {
                    // 窗口已结束：撤掉可能残留的常驻通知，不再补发。
                    TodoNotification.cancel(context, todo.id)
                    cancelEndAlarm(todo.id)
                    return
                }
                if (now >= todo.startAt) {
                    // v2.9.14 强提醒：豁免免扰照弹不顺延（TodoNotification.post 入口已换大卡）
                    if (todo.strongReminderEnabled &&
                        StrongReminderConfig.load(context).masterEnabled
                    ) {
                        TodoNotification.post(context, todo)
                    } else {
                        val resumeAt = QuietHours.adjustFireAt(QuietHours.load(context), now)
                        if (end != null && resumeAt >= end) {
                            // 免扰结束前窗口就结束了，不必再发。
                            TodoNotification.cancel(context, todo.id)
                        } else if (resumeAt > now) {
                            // 当前在免扰时段：延迟到时段结束（TodoScheduler 会再次顺延）。
                            schedule(todo.id, now + 1_000L)
                        } else {
                            TodoNotification.post(context, todo)
                        }
                    }
                } else {
                    schedule(todo.id, todo.startAt)
                }
                if (end != null && end > now) {
                    scheduleEnd(todo.id, end)
                }
            }
            else -> {
                // v2.9.14 强提醒：未完成挂到当天 24:00（复用窗口撤除闹钟撤大卡）
                if (todo.strongReminderEnabled &&
                    StrongReminderConfig.load(context).masterEnabled
                ) {
                    scheduleEnd(todo.id, endOfTodayMillis())
                }
                TodoPolicy.nextFireAt(todo, now)?.let { schedule(todo.id, it) }
            }
        }
    }

    private fun schedule(todoId: Long, fireAt: Long) =
        TodoScheduler.schedule(context, todoId, fireAt)

    /** 当天 24:00：间隔型/时间点待办强提醒大卡的自动撤卡点（未完成也熄火）。 */
    private fun endOfTodayMillis(): Long {
        val zone = ZoneId.systemDefault()
        return LocalDate.ofInstant(Instant.now(), zone).plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private fun scheduleEnd(todoId: Long, fireAt: Long) {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            (todoId + 1_000_000L).toInt(),
            Intent(context, TodoReceiver::class.java).apply {
                action = TodoReceiver.ACTION_END
                putExtra(TodoReceiver.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending)
        }
    }

    private fun cancelRuntime(id: Long) {
        TodoNotification.cancel(context, id)
        TodoScheduler.cancel(context, id)
        cancelEndAlarm(id)
    }

    private fun cancelEndAlarm(id: Long) {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(
            PendingIntent.getBroadcast(
                context,
                (id + 1_000_000L).toInt(),
                Intent(context, TodoReceiver::class.java).apply {
                    action = TodoReceiver.ACTION_END
                    putExtra(TodoReceiver.EXTRA_TODO_ID, id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }
}
