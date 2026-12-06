package com.example.focusreminder.todo.canvas

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Canvas 作业自动导入调度（v2.9.15）：昼间每小时一次（夜间窗口由 Worker 自行短路）。
 * WorkManager 周期任务开机自动恢复，无需 BOOT receiver（同 DailySummaryScheduler）；
 * ColorOS force-stop 后不调度，应用启动时的 scheduleFromConfig 会按需补导兜底。
 */
object CanvasAutoImportScheduler {

    private const val WORK_NAME = "canvas_auto_import"
    private const val ONCE_WORK_NAME = "canvas_auto_import_once"

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** 读取已保存配置并调度：设置页之外（如应用启动）统一走这里。 */
    fun scheduleFromConfig(context: Context) {
        schedule(context, CanvasImportConfig.load(context))
    }

    fun schedule(context: Context, config: CanvasImportConfig.Config) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!config.autoEnabled) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<CanvasAutoImportWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints)
            .addTag(WORK_NAME)
            .build()
        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        maybeCatchUp(context, config)
    }

    /** 立即跑一轮完整 Worker（含夜间判断），供设置卡「立即测试」与早晨补导共用。 */
    fun runOnceNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<CanvasAutoImportWorker>()
            .setConstraints(constraints)
            .addTag(WORK_NAME)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            ONCE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** 隔夜/久未同步补导：开着 + 有密钥 + 白天 + 距上次成功 ≥2h 才补；导入幂等，与周期 tick 撞车无害。 */
    private fun maybeCatchUp(context: Context, config: CanvasImportConfig.Config) {
        if (!config.configured) return
        if (CanvasAutoImportPolicy.isNight(LocalTime.now().hour)) return
        val lastSuccessAt = CanvasImportConfig.lastAutoSuccessAt(context)
        if (!CanvasAutoImportPolicy.catchUpNeeded(lastSuccessAt, System.currentTimeMillis())) return
        runOnceNow(context)
    }
}
