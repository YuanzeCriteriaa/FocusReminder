package com.example.focusreminder.todo.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.todo.data.TodoPolicy
import com.example.focusreminder.todo.data.TodoScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 代办触发：发通知并安排下一次（间隔策略）。
 * 窗口策略另有一个结束闹钟，到点撤除常驻通知。
 */
class TodoReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: run {
            Log.e("TodoReceiver", "application context 不可用")
            return
        }
        val todoId = intent.getLongExtra(EXTRA_TODO_ID, -1L)
        Log.d("TodoReceiver", "onReceive action=${intent.action} id=$todoId")
        if (todoId <= 0L) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = app.container.todoRepository
                val todo = repository.find(todoId)
                Log.d("TodoReceiver", "find($todoId) -> $todo")
                if (todo == null) return@launch
                when (intent.action) {
                    ACTION_END -> {
                        // 窗口结束：撤除常驻通知（未完成也不再到点提醒）。
                        TodoNotification.cancel(context, todoId)
                        repository.cancelAlarm(todoId)
                    }
                    else -> {
                        if (todo.completedAt == null && todo.enabled) {
                            TodoNotification.post(context, todo)
                            Log.d("TodoReceiver", "posted notification for $todoId")
                            scheduleNext(context, todo)
                        } else {
                            Log.d("TodoReceiver", "skip: completed=${todo.completedAt} enabled=${todo.enabled}")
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
