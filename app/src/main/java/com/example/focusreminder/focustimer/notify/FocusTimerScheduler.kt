package com.example.focusreminder.focustimer.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.focusreminder.FocusBookApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 专注计时精确闹钟调度：复用 TimetableFocusScheduler 模式，避开 42001/43001/44001。
 * 预约到期、倒计时到期、15 秒切出宽限与暂停超时互斥/共用单一 45001 闹钟。
 */
object FocusTimerScheduler {
    private const val REQUEST_CODE_ALARM = 45001

    fun schedule(context: Context, triggerAtMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmPendingIntent(context)
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }.onFailure {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi) }
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ALARM,
            Intent(context, FocusTimerReceiver::class.java).setAction(FocusTimerReceiver.ACTION_ALARM),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    private fun alarmPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ALARM,
            Intent(context, FocusTimerReceiver::class.java).setAction(FocusTimerReceiver.ACTION_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

/** 专注计时广播接收器：处理到点闹钟与常驻通知快捷按钮。 */
class FocusTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: return
        val action = intent.action ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val controller = app.container.focusTimerController
                when (action) {
                    ACTION_ALARM -> controller.reconcile()
                    ACTION_PAUSE -> controller.pauseManual()
                    ACTION_RESUME -> controller.resume()
                    ACTION_FINISH -> controller.finishEarly()
                    ACTION_SKIP_BREAK -> controller.skipBreak()
                    ACTION_START_FROM_RESERVATION -> controller.startFromReservation()
                }
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "com.example.focusreminder.focustimer.ACTION_ALARM"
        const val ACTION_PAUSE = "com.example.focusreminder.focustimer.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.focusreminder.focustimer.ACTION_RESUME"
        const val ACTION_FINISH = "com.example.focusreminder.focustimer.ACTION_FINISH"
        const val ACTION_SKIP_BREAK = "com.example.focusreminder.focustimer.ACTION_SKIP_BREAK"
        const val ACTION_START_FROM_RESERVATION = "com.example.focusreminder.focustimer.ACTION_START_FROM_RESERVATION"
    }
}
