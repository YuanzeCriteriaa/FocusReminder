package com.example.focusreminder

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay

/**
 * 周期性检测任务：每次被 WorkManager 调度时，在后台运行一段时间，
 * 持续轮询当前前台应用并累计停留时长，达到阈值即发通知。
 * 由系统调度，能较好对抗厂商对普通后台服务循环的冻结。
 */
class MonitorWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = RuleStore(applicationContext)
        val session = SessionStore(applicationContext)
        val helper = DetectionHelper(applicationContext, store, session)

        // 每次调度在这个 worker 进程里持续检测一段时间，提高触发机会
        // 每 5 秒检测一次，最多运行约 90 次（约 7.5 分钟）
        val maxTicks = 90
        for (i in 0 until maxTicks) {
            if (isStopped) { Log.d(TAG, "worker stopped"); break }
            try {
                helper.tick()
            } catch (e: Exception) {
                Log.e(TAG, "worker tick failed", e)
            }
            delay(POLL_INTERVAL_MS)
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "MonitorWorker"
        private const val POLL_INTERVAL_MS = 5_000L
    }
}
