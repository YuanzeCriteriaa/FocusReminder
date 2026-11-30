package com.example.focusreminder.core.strongreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.notify.ReminderReceiver
import com.example.focusreminder.core.database.TodoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 强提醒大卡按钮（v2.9.14）：课程「开专注」、待办「✓ 完成」、提醒「✓ 完成」。
 * 提醒完成直接转发 ReminderReceiver.ACTION_COMPLETE（贪睡/跳过链路不动）。
 */
class StrongReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(StrongReminderNotification.EXTRA_ITEM_ID, -1L)
        val occurrenceKey = intent.getLongExtra(StrongReminderNotification.EXTRA_OCCURRENCE_KEY, -1L)
        if (itemId <= 0L) return
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    StrongReminderNotification.ACTION_FOCUS -> startFocus(app)
                    StrongReminderNotification.ACTION_TODO_DONE -> {
                        val repository = app.container.todoRepository
                        // 完成即撤（complete 内部 cancelRuntime 会连原通知一起清）
                        repository.complete(itemId)
                        StrongReminderNotification.cancel(
                            context, StrongReminderCard.TYPE_TODO, itemId, occurrenceKey
                        )
                    }
                    StrongReminderNotification.ACTION_REMINDER_DONE -> {
                        // 转发给提醒链路的「完成」：撤大卡 + 推进 occurrence 状态
                        StrongReminderNotification.cancel(
                            context, StrongReminderCard.TYPE_REMINDER, itemId, occurrenceKey
                        )
                        context.sendBroadcast(
                            Intent(context, ReminderReceiver::class.java).apply {
                                action = ReminderReceiver.ACTION_COMPLETE
                                putExtra(ReminderReceiver.EXTRA_REMINDER_ID, itemId)
                                putExtra(ReminderReceiver.EXTRA_SCHEDULED_AT, occurrenceKey)
                            }
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("StrongReminderAction", "handle failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** 真启动专注：切到默认预设（同课表联动 switchPreset 强制接管；无默认预设则忽略）。 */
    private suspend fun startFocus(app: FocusBookApplication) {
        val manager = app.container.focusPresetManager
        val state = manager.state.value
        if (state.defaultPresetId.isBlank()) return
        manager.switchPreset(state.defaultPresetId, 0L)
    }
}
