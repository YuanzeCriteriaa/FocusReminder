package com.example.focusreminder.core.notification

import android.content.Context
import com.google.gson.Gson

/**
 * 类别级普通通知总开关（v2.11.0「通知规则收编」）：日历「管理」弹窗新增「通知规则」区，
 * 五类到点弹的普通通知各一个总闸，在触发点直接 return。
 * 只停普通通知：数据、逐条配置不动；常驻汇总照发（与页面三态同原则）；
 * 强提醒链不拦——由各条目强提醒开关 + 强提醒总开关自己管。
 */
object NotificationRules {

    data class State(
        /** 日程提醒（含课程）：CalendarReminderReceiver 的普通通知 */
        val calendarReminder: Boolean = true,
        /** 提醒条目：ReminderNotification 的普通通知 */
        val reminderAlert: Boolean = true,
        /** 截止：提前提醒行 + 到点补弹（TaskDueNotification） */
        val taskDue: Boolean = true,
        /** 待办：普通/常驻强通知（Wakeup 大卡不拦） */
        val todo: Boolean = true,
        /** 作业到点弹（常驻汇总不拦） */
        val assignmentDue: Boolean = true
    )

    fun load(context: Context): State {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return State()
        return runCatching { gson.fromJson(raw, State::class.java) }
            .getOrNull() ?: State()
    }

    fun save(context: Context, state: State) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, gson.toJson(state)).apply()
    }

    private const val PREFS = "notification_rules"
    private const val KEY = "config"
    private val gson = Gson()
}
