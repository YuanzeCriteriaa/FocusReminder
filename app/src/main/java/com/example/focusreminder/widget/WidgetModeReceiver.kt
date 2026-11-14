package com.example.focusreminder.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 胶囊切换广播接收器（替代透明中转 Activity，消除桌面转场导致的整卡变形）。
 *
 * 关键：Glance 内置 actionRunCallback 的广播在 ColorOS 会被已停止/冻结进程
 * 丢弃（v2.9.6 真机实锤）。这里改用自定义 receiver，intent 显式加
 * FLAG_INCLUDE_STOPPED_PACKAGES（标准 Android 默认拒收已停止包的广播，
 * Glance 内置 PendingIntent 没加该标志——真机验证冷进程可达）。
 * 无 Activity = 无转场动画 + 无启动开销。数据链路（写模式+渲染+推送）
 * 热态 5-30ms 全通。
 *
 * 渲染走快照缓存（不查 Room）：快照缺失（跨天/缓存被清）或渲染
 * 超时/失败时，fallback 拉起透明中转 Activity（保持前台保活 20s 的老路径）。
 *
 * 已知限制（2026-11-14 真机深度排查，8 种 APP 端手段均无法绕过）：
 * ColorOS 桌面把 widget 画进快照纹理，RemoteViews 更新只落到离屏视图，
 * 可见画面要等下一次 widget 触摸才用「上一次」的内容重截（慢一拍）。
 * 已试无效：原样 options 回发、MIN_WIDTH 抖动、updateAppWidget(null)
 * （ROM 直接 NPE）、加载布局硬复位（会让桌面把加载圈画上去，更糟）、
 * 延迟补推（还会被 inflateAsync 的取消信号掐掉）、重加 widget、
 * 移到第一屏、重启手机。模式数据永远即时正确，仅可见纹理滞后一次交互。
 */
class WidgetModeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val requested = when (intent.action) {
            ACTION_SWITCH_SCHEDULE -> WIDGET_MODE_SCHEDULE
            ACTION_SWITCH_TODO -> WIDGET_MODE_TODO
            else -> intent.getStringExtra(WidgetModeTrampolineActivity.EXTRA_WIDGET_MODE)
        }
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val startedAt = SystemClock.elapsedRealtime()
                val target = if (
                    requested == WIDGET_MODE_SCHEDULE || requested == WIDGET_MODE_TODO
                ) {
                    requested
                } else {
                    // extras 编组失败的降级：切到另一个模式，保证点了总有反应
                    if (WidgetModePrefs.get(appContext) == WIDGET_MODE_SCHEDULE) {
                        WIDGET_MODE_TODO
                    } else {
                        WIDGET_MODE_SCHEDULE
                    }
                }
                val done = try {
                    withTimeoutOrNull(SWITCH_TIMEOUT_MS) {
                        renderFromSnapshot(appContext, target)
                    } ?: false
                } catch (e: Exception) {
                    Log.e(TAG, "receiver render failed", e)
                    false
                }
                Log.d(
                    TAG,
                    "receiver done=$done mode=$requested " +
                        "latency=${SystemClock.elapsedRealtime() - startedAt}ms"
                )
                if (!done) fallbackToTrampoline(appContext, target)
            } finally {
                pendingResult.finish()
            }
        }
    }

    /** 快照渲染：写模式 → 标记快速路径 → updateAll（provideGlance 里取快照渲染）。 */
    private suspend fun renderFromSnapshot(context: Context, target: String): Boolean {
        val snapshot = WidgetSnapshotCache.load(context) ?: return false
        WidgetModePrefs.set(context, target)
        TodayOverviewWidget.pendingFastMode = target
        val result = runCatching { TodayOverviewWidget().updateAll(context) }
        if (result.isFailure) {
            TodayOverviewWidget.pendingFastMode = null
            Log.e(TAG, "snapshot render failed", result.exceptionOrNull())
            return false
        }
        return true
    }

    private fun fallbackToTrampoline(context: Context, target: String) {
        runCatching {
            context.startActivity(
                Intent(context, WidgetModeTrampolineActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(WidgetModeTrampolineActivity.EXTRA_WIDGET_MODE, target)
                }
            )
        }.onFailure { Log.e(TAG, "trampoline fallback failed", it) }
    }

    companion object {
        private const val TAG = "WidgetOverview"

        // goAsync 的 receiver 窗口约 10s，超时兜底值取 8s，其余交给中转 Activity
        private const val SWITCH_TIMEOUT_MS = 8_000L

        const val ACTION_SWITCH_SCHEDULE = "com.example.focusreminder.widget.SWITCH_SCHEDULE"
        const val ACTION_SWITCH_TODO = "com.example.focusreminder.widget.SWITCH_TODO"

        /**
         * 胶囊点击 intent：component 显式 + FLAG_INCLUDE_STOPPED_PACKAGES。
         * applicationId 固定为 com.example.focusreminder（widget 包内硬编码）。
         */
        fun switchIntent(mode: String): Intent =
            Intent(if (mode == WIDGET_MODE_TODO) ACTION_SWITCH_TODO else ACTION_SWITCH_SCHEDULE)
                .setClassName("com.example.focusreminder", WidgetModeReceiver::class.java.name)
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
    }
}
