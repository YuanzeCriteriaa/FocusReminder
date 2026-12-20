package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.core.strongreminder.StrongReminderScheduler
import com.example.focusreminder.focus.preset.TimetableFocusScheduler
import com.example.focusreminder.focus.service.HealthCheckScheduler
import com.example.focusreminder.widget.WidgetTimetableScheduler
import kotlinx.coroutines.launch

/**
 * 开机/重启或应用更新后恢复监控状态、健康检查、日历提醒和待办，不启动设置页或 Activity。
 */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val app = context.applicationContext as? FocusBookApplication
        if (app != null) {
            app.container.appScope.launch {
                app.container.calendarRepository.rescheduleAll(context)
                app.container.reminderRepository.rescheduleAll()
                app.container.todoRepository.rescheduleAll()
                // 独立作业模块：开机/覆盖安装后重排截止闹钟 + 重建汇总常驻（v2.9.9）
                app.container.assignmentRepository.rescheduleAll()
                // C 今日课表卡：开机/覆盖安装后重排 0 点/课程边界闹钟
                WidgetTimetableScheduler.scheduleFromData(context)
                // 课表联动专注：开机/覆盖安装后对账 + 重排边界闹钟链
                TimetableFocusScheduler.reconcileAndSchedule(context)
                // 强提醒（v2.9.14）：开机/覆盖安装后重放大卡事件点链（含残留卡清理）
                StrongReminderScheduler.reconcileAndSchedule(context)
                // 专注计时（v2.15.0）：开机/覆盖安装后恢复/结算运行中的计时与预约闹钟
                runCatching {
                    app.container.focusTimerRepository.ensureSeeded()
                    app.container.focusTimerController.reconcile()
                }
            }
        }

        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) return

        val state = MonitorState(context)
        if (!state.enabled) {
            HealthCheckScheduler.cancel(context)
            return
        }

        if (state.pausedUntil > System.currentTimeMillis()) {
            HealthCheckScheduler.cancel(context)
        } else {
            HealthCheckScheduler.schedule(context)
        }
    }
}
