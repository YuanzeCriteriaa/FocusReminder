package com.example.focusreminder.focus.preset

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.FocusBookApplication
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 课表联动专注（v2.9.7）调度：复用 C 卡 WidgetTimetableScheduler 闹钟链模式——
 * 触发后 reconcile（按当前时刻落在哪个课时窗决定开会话/切回默认），再排下一条，
 * 链随触发自续；午夜兜底触发让 8 天滚动窗口的边界链不断链。
 * 会话本体走 FocusPresetManager.switchPreset（规则快照整体替换 = 强制接管；
 * activeUntil 到期由 checkExpiry 轮询兜底切回默认）。
 */
object TimetableFocusScheduler {
    private const val ACTION = "com.example.focusreminder.focus.preset.ACTION_TIMETABLE_FOCUS"
    private const val REQUEST_CODE = 43001
    private const val MIN_GAP_MILLIS = 500L

    /** 课表边界滚动窗口：每次 reconcile 向前看 8 天，覆盖周六课表跨周衔接。 */
    private const val LOOKAHEAD_DAYS = 8L
    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

    fun scheduleNext(context: Context, triggerAtMillis: Long) {
        if (triggerAtMillis <= System.currentTimeMillis() + MIN_GAP_MILLIS) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, TimetableFocusReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                // 精确闹钟未授权：降级为非精确，靠应用启动/导入课表/午夜链对齐
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, TimetableFocusReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
    }

    /**
     * 对账 + 重排：唯一的状态决策入口。闹钟触发、应用启动、开机、导入课表、
     * 配置保存后都调它；幂等。
     */
    suspend fun reconcileAndSchedule(context: Context) {
        val app = context.applicationContext as? FocusBookApplication ?: return
        val container = app.container
        val config = TimetableFocusLink.load(context)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val todayStart = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
            .atStartOfDay(zone).toInstant().toEpochMilli()
        var nextTrigger: Long? = null

        if (config.configured) {
            val occurrences = container.icsRepository.occurrencesBetween(
                todayStart,
                todayStart + LOOKAHEAD_DAYS * DAY_MILLIS
            )
            val windows = TimetableFocusLogic.classWindows(
                occurrences,
                config.leadMinutes * 60_000L
            )
            val current = TimetableFocusLogic.currentWindow(windows, now)
            if (current != null) {
                ensureClassSession(context, container, config, current)
            } else if (TimetableFocusLink.isSessionActive(context)) {
                endClassSession(context, container, config.presetId)
            }
            nextTrigger = TimetableFocusLogic.nextTriggerAt(windows, now, todayStart + DAY_MILLIS)
        } else if (TimetableFocusLink.isSessionActive(context)) {
            // 联动被关闭或预设被清空：结束课表驱动会话
            endClassSession(context, container, config.presetId)
        }

        if (nextTrigger != null) {
            scheduleNext(context, nextTrigger)
        } else {
            cancel(context)
        }
    }

    /** 当前是否处于课时窗内（供课中手开收编查询），不在返回 null。 */
    suspend fun currentWindow(
        context: Context,
        config: TimetableFocusLink.Config
    ): TimetableFocusLogic.ClassWindow? {
        if (!config.configured) return null
        val app = context.applicationContext as? FocusBookApplication ?: return null
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val todayStart = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
            .atStartOfDay(zone).toInstant().toEpochMilli()
        val occurrences = app.container.icsRepository.occurrencesBetween(
            todayStart,
            todayStart + LOOKAHEAD_DAYS * DAY_MILLIS
        )
        val windows = TimetableFocusLogic.classWindows(occurrences, config.leadMinutes * 60_000L)
        return TimetableFocusLogic.currentWindow(windows, now)
    }

    /**
     * 课时窗内确保会话是上课模式预设。switchPreset 本身就是强制接管
     * （规则快照整体替换）；手动开启的会话就此被换掉且不恢复。
     */
    private suspend fun ensureClassSession(
        context: Context,
        container: com.example.focusreminder.core.di.AppContainer,
        config: TimetableFocusLink.Config,
        current: TimetableFocusLogic.ClassWindow
    ) {
        val manager = container.focusPresetManager
        val state = manager.state.value
        val alreadyLinked = state.activePresetId == config.presetId &&
            TimetableFocusLink.isSessionActive(context)
        if (alreadyLinked) return
        val duration = (current.endAt - System.currentTimeMillis()).coerceAtLeast(60_000L)
        val switched = manager.switchPreset(config.presetId, duration)
        if (!switched) return // 预设已被删除：不标记、不通知，下次边界重试
        TimetableFocusLink.markSessionActive(context, true)
        // 上课模式选的就是默认预设时没有会话语义（activeUntil 恒 0），静默即可
        if (config.presetId != state.defaultPresetId) {
            TimetableFocusNotification.post(context, current.title, current.endAt)
        }
    }

    /** 下课/联动关闭：若当前会话仍是课表驱动的上课模式，切回默认预设（不恢复原会话）。 */
    private suspend fun endClassSession(
        context: Context,
        container: com.example.focusreminder.core.di.AppContainer,
        linkedPresetId: String
    ) {
        TimetableFocusLink.markSessionActive(context, false)
        val manager = container.focusPresetManager
        val state = manager.state.value
        if (state.activePresetId == linkedPresetId && state.activePresetId != state.defaultPresetId) {
            manager.switchPreset(state.defaultPresetId, 0L)
        }
    }
}

/** 闹钟触发：对账（开会话/切回默认）+ 排下一条边界。 */
class TimetableFocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TIMETABLE_FOCUS) return
        val pending = goAsync()
        // 原生 goAsync + 自管协程（对齐 WidgetTimetableRefreshReceiver 的 HANDOFF 约束）
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                runCatching { TimetableFocusScheduler.reconcileAndSchedule(context) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TIMETABLE_FOCUS =
            "com.example.focusreminder.focus.preset.ACTION_TIMETABLE_FOCUS"
    }
}
