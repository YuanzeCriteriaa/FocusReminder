package com.example.focusreminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 前台服务：周期性查询当前前台应用，累计在目标应用内的连续停留时长，
 * 超过对应规则的阈值后弹出通知提醒。
 */
class MonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private lateinit var store: RuleStore
    private lateinit var session: SessionStore

    // 用主线程 Handler 做定时检测，比协程在 IO 线程上更不容易被厂商后台策略冻结
    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            try {
                tick()
            } catch (e: Exception) {
                Log.e(TAG, "tick failed", e)
            }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    companion object {
        private const val TAG = "MonitorService"
        private const val CHANNEL_ID = "focus_reminder_alert"
        private const val CHANNEL_ID_FGS = "focus_reminder_fgs"
        private const val NOTIF_ALERT_ID = 1
        private const val NOTIF_FGS_ID = 2
        const val ACTION_START = "com.example.focusreminder.START"
        const val ACTION_STOP = "com.example.focusreminder.STOP"
        const val POLL_INTERVAL_MS = 5_000L

        fun start(context: Context) {
            isRunning.set(true)
            val intent = Intent(context, MonitorService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            isRunning.set(false)
            val intent = Intent(context, MonitorService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        private val isRunning = java.util.concurrent.atomic.AtomicBoolean(false)

        fun isRunning(): Boolean = isRunning.get()
    }

    override fun onCreate() {
        super.onCreate()
        store = RuleStore(this)
        session = SessionStore(this)
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIF_FGS_ID, buildFgsNotification())
                startMonitoring()
                return START_STICKY
            }
        }
    }

    private fun startMonitoring() {
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)   // 立即执行一次后自动循环
    }

    private fun tick() {
        // 委托给统一的检测逻辑（含短离开暂停/续算、多应用独立累计等新算法），
        // 避免本服务维护一套过时的计时实现。
        if (helper == null) {
            helper = DetectionHelper(this, store, session)
        }
        helper!!.tick()
    }

    private var helper: DetectionHelper? = null

    /** 获取当前前台应用的包名（通过最近一次 MOVE_TO_FOREGROUND 事件判断真正的前台应用） */
    private fun getForegroundPackage(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val begin = end - 60_000
        val events = usm.queryEvents(begin, end)
        val event = UsageEvents.Event()
        var foreground: String? = null
        var lastEventType = -1
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    foreground = event.packageName
                    lastEventType = event.eventType
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    // 应用切到后台，前台状态失效
                    if (event.packageName == foreground) foreground = null
                    lastEventType = event.eventType
                }
            }
        }
        Log.d(TAG, "getForegroundPackage -> $foreground  (事件类型=$lastEventType)")
        // 如果前台是监控 App 自己，视为“没有在监控目标应用”
        if (foreground == packageName) return null
        return foreground
    }

    private fun notifyAlert(rule: Rule) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val content = rule.message.ifBlank { "你已在「${rule.appLabel}」停留超过阈值，注意休息！" }

        val pi = PendingIntent.getActivity(
            this, rule.id.toInt(),
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(rule.appLabel)
                .setContentText(content)
                .setStyle(Notification.BigTextStyle().bigText(content))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(rule.appLabel)
                .setContentText(content)
                .setStyle(Notification.BigTextStyle().bigText(content))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
        }

        nm.notify(rule.id.toInt(), notif)
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "提醒", NotificationManager.IMPORTANCE_HIGH)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID_FGS, "监控服务", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildFgsNotification(): Notification {
        val content = "正在监控应用使用时长…"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID_FGS)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("专注提醒监控中")
                .setContentText(content)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("专注提醒监控中")
                .setContentText(content)
                .setOngoing(true)
                .build()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
