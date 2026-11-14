package com.example.focusreminder.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.updateAll
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 跨天自动刷新：每天 0 点精确闹钟触发全量 load() + 渲染 + 重建快照。
 * 排程点：APP 启动（FocusBookApplication）、开机/覆盖安装（StartupReceiver）。
 * force-stop 会取消闹钟，下次打开 APP 自动恢复；系统 30min
 * updatePeriodMillis 刷新仍是最终兜底。
 */
object WidgetMidnightRefresher {

    private const val TAG = "WidgetOverview"
    private const val ACTION = "com.example.focusreminder.widget.ACTION_MIDNIGHT_REFRESH"

    fun schedule(context: Context) {
        val appContext = context.applicationContext
        val zone = ZoneId.systemDefault()
        val triggerAt = LocalDate.now(zone).plusDays(1).atStartOfDay(zone)
            .toInstant().toEpochMilli()
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            appContext,
            0,
            Intent(appContext, WidgetMidnightReceiver::class.java).apply {
                action = ACTION
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
        Log.d(TAG, "midnight refresh scheduled triggerAt=$triggerAt")
    }
}

class WidgetMidnightReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                // 先排下一天：即使本次渲染被系统掐掉，也不影响明天的自动刷新
                runCatching { WidgetMidnightRefresher.schedule(appContext) }
                val result = runCatching {
                    val data = TodayOverviewData.load(appContext)
                    WidgetSnapshotCache.save(appContext, data)
                    TodayOverviewWidget().updateAll(appContext)
                }
                Log.d(
                    "WidgetOverview",
                    "midnight refresh ok=${result.isSuccess}",
                    result.exceptionOrNull()
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
