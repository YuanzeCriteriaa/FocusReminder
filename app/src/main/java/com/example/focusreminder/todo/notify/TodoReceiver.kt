package com.example.focusreminder.todo.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.QuietHours
import com.example.focusreminder.core.strongreminder.StrongReminderConfig
import com.example.focusreminder.core.strongreminder.StrongTtsService
import com.example.focusreminder.todo.data.TodoPolicy
import com.example.focusreminder.todo.data.TodoScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 待办触发：发通知并安排下一次（间隔策略）。
 * 窗口策略另有一个结束闹钟，到点撤除常驻通知。
 */
class TodoReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: run {
            Log.e("TodoReceiver", "application context 不可用")
            return
        }
        val todoId = intent.getLongExtra(EXTRA_TODO_ID, -1L)
        if (todoId <= 0L) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = app.container.todoRepository
                val todo = repository.find(todoId) ?: return@launch
                val now = System.currentTimeMillis()
                when (intent.action) {
                    ACTION_END -> {
                        // 窗口结束：撤除常驻通知（未完成也不再到点提醒）。
                        TodoNotification.cancel(context, todoId)
                        repository.cancelAlarm(todoId)
                    }
                    else -> {
                        if (todo.completedAt != null || !todo.enabled) {
                            TodoNotification.cancel(context, todoId)
                            return@launch
                        }
                        // 免扰顺延可能已越过窗口结束时刻，此时不再补发。
                        if (TodoPolicy.windowExpired(todo, now)) {
                            TodoNotification.cancel(context, todoId)
                            repository.cancelAlarm(todoId)
                            return@launch
                        }
                        // v2.9.14 强提醒：豁免免扰照弹不顺延（同 v2.9.11 截止先例），到点播报。
                        if (todo.strongReminderEnabled &&
                            StrongReminderConfig.load(context).masterEnabled
                        ) {
                            TodoNotification.post(context, todo)
                            // 日历页「隐藏·静默」：卡已被闸拦下，播报同随停；排下一轮照旧。
                            if (!PageDisplayConfig.isDisturbancePaused(
                                    context, PageDisplayConfig.Page.CALENDAR
                                )
                            ) {
                                StrongTtsService.speakFromAlarm(context, "${todo.title}，到待办时间")
                            }
                            scheduleNext(context, todo)
                            return@launch
                        }
                        val resumeAt = QuietHours.adjustFireAt(QuietHours.load(context), now)
                        when {
                            resumeAt > now -> {
                                // 当前仍在免扰时段：顺延到时段结束再发；窗口到点则直接取消。
                                if (TodoPolicy.windowExpired(todo, resumeAt)) {
                                    TodoNotification.cancel(context, todoId)
                                    repository.cancelAlarm(todoId)
                                } else {
                                    TodoScheduler.schedule(context, todoId, now + 1_000L)
                                }
                            }
                            else -> {
                                TodoNotification.post(context, todo)
                                scheduleNext(context, todo)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("TodoReceiver", "handle failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private fun scheduleNext(context: Context, todo: TodoEntity) {
        TodoPolicy.nextFireAt(todo, System.currentTimeMillis())?.let {
            TodoScheduler.schedule(context, todo.id, it)
        }
    }

    companion object {
        const val ACTION_FIRE = "com.example.focusreminder.todo.ACTION_FIRE"
        const val ACTION_END = "com.example.focusreminder.todo.ACTION_END"
        const val EXTRA_TODO_ID = "todo_id"
    }
}
