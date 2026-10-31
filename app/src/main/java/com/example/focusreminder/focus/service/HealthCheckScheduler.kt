package com.example.focusreminder.focus.service

import android.content.Context
import android.os.SystemClock
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent

/**
 * 健康检查闹钟：不用于检测，只检查无障碍服务心跳是否过期。
 * 监控开启且未暂停时每 60 秒检查一次；停止监控时取消。
 */
object HealthCheckScheduler {

    const val ACTION = "com.example.focusreminder.ACTION_HEALTH_CHECK"
    private const val INTERVAL_MS = 60_000L
    private const val REQUEST_CODE = 9_001

    fun schedule(context: Context) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(appContext)
        am.setRepeating(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + INTERVAL_MS,
            INTERVAL_MS,
            pi
        )
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(appContext))
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, HealthCheckReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
