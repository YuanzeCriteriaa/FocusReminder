package com.example.focusreminder.bookkeeping.notify

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * 每日记账/预算汇总，触发时间由设置页的「记账每日提醒」配置（默认 21:30）。
 * WorkManager 周期任务开机自动恢复，无需 BOOT receiver。
 */
object DailySummaryScheduler {

    private const val WORK_NAME = "daily_bookkeeping_summary"

    /** 读取已保存配置并调度：设置页之外（如应用启动）统一走这里。 */
    fun scheduleFromConfig(context: Context) {
        schedule(context, DailySummaryConfig.load(context))
    }

    fun schedule(context: Context, config: DailySummaryConfig.Config) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!config.enabled) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val c = config.effective()
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(c.minuteOfDay / 60, c.minuteOfDay % 60)
        if (!next.isAfter(now)) {
            next = next.plusDays(1)
        }
        val delay = Duration.between(now, next).toMillis().coerceAtLeast(0L)
        val request = PeriodicWorkRequestBuilder<DailySummaryWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(WORK_NAME)
            .build()
        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}
