package com.example.focusreminder

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.focusreminder.bookkeeping.notify.DailySummaryScheduler
import com.example.focusreminder.core.di.AppContainer
import com.example.focusreminder.core.strongreminder.StrongNameRules
import com.example.focusreminder.core.strongreminder.StrongReminderScheduler
import com.example.focusreminder.focus.preset.TimetableFocusScheduler
import com.example.focusreminder.settings.acceptance.AcceptanceSelfCheck
import com.example.focusreminder.todo.canvas.CanvasAutoImportScheduler
import com.example.focusreminder.widget.WidgetTimetableScheduler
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
            // 独立作业模块：重排截止闹钟 + 重建汇总常驻（v2.9.9）
            container.assignmentRepository.rescheduleAll()
            // C 今日课表卡：重排 0 点/课程边界精确闹钟（进程死亡后闹钟仍在，此处兜底）
            WidgetTimetableScheduler.scheduleFromData(this@FocusBookApplication)
            // 课表联动专注：对账（课时窗内补开会话）+ 重排边界闹钟链
            TimetableFocusScheduler.reconcileAndSchedule(this@FocusBookApplication)
            // 强提醒（v2.9.14）：重放大卡事件点链（进程死亡后兜底 + 残留卡清理）
            StrongReminderScheduler.reconcileAndSchedule(this@FocusBookApplication)
            // v2.9.14 按名管理前置：存量课程一次性全默认开（仅升级后首个启动执行）
            StrongNameRules.migrateFromGsonIfNeeded(this@FocusBookApplication)
            if (StrongNameRules.consumeCoursesSeed(this@FocusBookApplication)) {
                container.database.icsEventDao().enableAllStrongReminder()
            }
            // 独立 AI 助手（v2.13.0）：应用重启后自动清理进程被杀残留的僵尸 STREAMING 状态
            runCatching { container.aiSessionRepository.cleanupZombieStreamingStates() }
            // 专注计时（v2.15.0）：种子默认专注链/打卡项，并结算进程被杀期间到期的计时/预约/暂停
            runCatching {
                container.focusTimerRepository.ensureSeeded()
                container.focusTimerController.reconcile()
            }
            // 验收助手（v2.9.16）：覆盖安装/首装后延迟 8s 跑只读自检（不阻塞启动、零通知副作用）
            AcceptanceSelfCheck.maybeRunAfterUpgrade(this@FocusBookApplication)
        }
        DailySummaryScheduler.scheduleFromConfig(this)
        // Canvas 作业自动导入（v2.9.15）：昼间每小时周期任务（关闭时自动取消；隔夜补导在内部判定）
        CanvasAutoImportScheduler.scheduleFromConfig(this)
        // B 快捷打卡卡：分类表/预设切换驱动的自动刷新（去抖 1.5s）
        container.registerWidgetRefresh()
        // 课表联动专注：导入/重导/清空课表后立即重排
        container.registerTimetableFocusRefresh()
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
