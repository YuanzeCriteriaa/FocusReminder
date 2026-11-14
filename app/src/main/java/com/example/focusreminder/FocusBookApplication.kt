package com.example.focusreminder

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.focusreminder.bookkeeping.notify.DailySummaryScheduler
import com.example.focusreminder.core.di.AppContainer
import com.example.focusreminder.widget.WidgetMidnightRefresher
import kotlinx.coroutines.launch

class FocusBookApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        cancelLegacyV1Alarm()
        container = AppContainer(this)
        container.appScope.launch {
            container.v1Migration.migrateIfNeeded()
            container.focusRuleRepository.refresh()
            container.bookkeepingRepository.ensureSeeded()
            container.calendarRepository.ensureSeeded()
            container.notificationDraftRepository.ensureSeeded()
            container.reminderRepository.rescheduleAll()
            container.todoRepository.rescheduleAll()
        }
        DailySummaryScheduler.scheduleFromConfig(this)
        WidgetMidnightRefresher.schedule(this)
        container.registerWidgetRefresh()
    }

    /**
     * v1 的 30 秒周期闹钟指向已删除的 AlarmReceiver。
     * 覆盖安装后系统仍保留这个 PendingIntent，需要主动取消，避免继续唤醒。
     */
    private fun cancelLegacyV1Alarm() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent().apply {
                setClassName(packageName, "com.example.focusreminder.AlarmReceiver")
                action = "com.example.focusreminder.ACTION_MONITOR_ALARM"
            }
            val pending = PendingIntent.getBroadcast(
                this,
                0,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) {
                am.cancel(pending)
                pending.cancel()
            }
        } catch (_: Exception) {
            // 兼容清理失败不应阻止应用启动
        }
    }
}
