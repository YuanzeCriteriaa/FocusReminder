package com.example.focusreminder.widget

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 胶囊切换中转页（透明、渲染完成后才 finish）。
 *
 * 为什么不走 Glance 的 actionRunCallback（广播）：ColorOS 会丢弃发往
 * 已停止/被冻结进程的广播——冷进程下点胶囊只有触摸动画、广播静默丢失
 * （真机实测 force-stop 与 am kill 后均无任何投递日志）。widget 的
 * PendingIntent 启动 Activity 不受此限制，能可靠拉起进程。
 *
 * 生命周期设计（真机踩坑结论，三个坑都实测过）：
 * - 不能立即 finish：进程会被 ColorOS 秒回收，后台协程随机被掐断；
 * - 不能主线程 runBlocking 阻塞等待渲染：Glance 的 Compose 渲染依赖主线程
 *   消息队列，阻塞主线程会随机死锁/异常（写模式总成功、渲染随机失败）；
 * - WorkManager 兜底在 force-stop 后的包上不调度，只能当保险。
 * 因此：保持透明页前台（进程保活），后台线程写模式+渲染，完成后 finish；
 * 12s 强制 finish 兜底，防止异常时透明页挡住桌面触摸。
 */
class WidgetModeTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appContext = applicationContext
        val requested = intent?.getStringExtra(EXTRA_WIDGET_MODE)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            // 冷启动下 load+组合+binder 推送实测可超过 12s（曾因此被掐导致画面不刷新），
            // 超时放宽到 20s；正常 ~2-4s，超时仅是异常兜底
            val finished = withTimeoutOrNull(20_000) {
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
                WidgetModePrefs.set(appContext, target)
                runCatching { TodayOverviewWidget().updateAll(appContext) }
                    .onFailure {
                        Log.e("WidgetOverview", "trampoline render failed", it)
                    }
                true
            } ?: false
            Log.d("WidgetOverview", "trampoline finished=$finished mode=$requested")
            Handler(Looper.getMainLooper()).post { finish() }
        }
    }

    companion object {
        /** 与 TodayOverviewWidget 里 ModeParam 的 key 保持一致（编组为 intent extra）。 */
        const val EXTRA_WIDGET_MODE = "widget_mode"
    }
}

/** 同步渲染失败时的保险重绘（正常由中转页完成）。 */
class WidgetRenderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runCatching { TodayOverviewWidget().updateAll(applicationContext) }
        return Result.success()
    }
}
