package com.example.focusreminder.widget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.glance.appwidget.updateAll
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.MonitorState
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.focus.service.HealthCheckScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 「开始专注」广播（B 卡专注按钮）。遵守 v2.9.6 约束：
 * - 自定义 receiver + FLAG_INCLUDE_STOPPED_PACKAGES（Glance actionRunCallback
 *   在 ColorOS 会被已停止/冻结进程丢弃，真机实锤）；
 * - 原生 goAsync() + 自管协程（Glance 的 goAsync 扩展是 internal）；
 * - 反馈走通知，不依赖卡片重绘（ColorOS 桌面纹理慢一拍）。
 *
 * 行为：按配置切换预设（空 = 跟随当前激活，不切换）→ 打开监控开关 →
 * 重排健康检查 → 确认通知 → 刷新卡片。
 */
class WidgetFocusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_START_FOCUS) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val startedAt = System.currentTimeMillis()
                val result = runCatching { startFocus(appContext) }
                    .onFailure { Log.e(TAG, "start focus failed", it) }
                Log.d(TAG, "done ok=${result.isSuccess} latency=${System.currentTimeMillis() - startedAt}ms")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun startFocus(context: Context) {
        // 前置：无障碍服务是检测的唯一执行者，未开启时专注不会生效
        if (!MonitorAccessibilityService.isEnabled(context)) {
            postNotification(
                context,
                "专注未开始：无障碍服务未开启",
                "点此打开 APP，在「权限与监控」中开启。"
            )
            return
        }
        val app = context as? FocusBookApplication
        if (app != null) {
            val config = QuickCheckInConfig.load(context)
            val manager = app.container.focusPresetManager
            manager.ensureInitialized()
            val state = manager.state.value
            if (config.presetId.isNotEmpty() && config.presetId != state.activePresetId) {
                val switched = runCatching { manager.switchPreset(config.presetId) }
                    .getOrElse { Log.e(TAG, "switch preset failed", it); false }
                if (!switched) {
                    Log.w(TAG, "preset ${config.presetId} not found, keep current")
                }
            }
            val presetName = manager.state.value.activePreset?.name ?: "默认"
            val wasRunning = MonitorState(context).enabled
            enableMonitoring(context)
            postNotification(
                context,
                if (wasRunning) "专注监控运行中 · $presetName" else "已开始专注 · $presetName",
                "当前预设：$presetName（点此打开 APP）"
            )
        } else {
            enableMonitoring(context)
        }
        runCatching { QuickCheckInWidget().updateAll(context) }
            .onFailure { Log.e(TAG, "widget update failed", it) }
    }

    private fun enableMonitoring(context: Context) {
        val monitorState = MonitorState(context)
        monitorState.enabled = true
        monitorState.enabledAt = System.currentTimeMillis()
        monitorState.pausedUntil = 0L
        HealthCheckScheduler.schedule(context)
        MonitorAccessibilityService.cancelHealthNotification(context)
    }

    private fun postNotification(context: Context, title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "小组件操作", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "focus")
        }
        val pi = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NotificationIds.WIDGET_QUICK, notification) }
    }

    companion object {
        private const val TAG = "WidgetQuick"

        private const val CHANNEL_ID = "widget_actions"
        private const val REQUEST_CODE = 2_001

        const val ACTION_START_FOCUS = "com.example.focusreminder.widget.ACTION_START_FOCUS"

        /** 专注按钮点击 intent：component 显式 + FLAG_INCLUDE_STOPPED_PACKAGES（冷进程可达）。 */
        fun startIntent(): Intent =
            Intent(ACTION_START_FOCUS)
                .setClassName("com.example.focusreminder", WidgetFocusReceiver::class.java.name)
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
    }
}
