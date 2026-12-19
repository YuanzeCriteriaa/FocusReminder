package com.example.focusreminder.todo.canvas

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.notification.NotificationIds
import java.time.LocalTime

/**
 * Canvas 作业自动导入 Worker（v2.9.15）：昼间每小时跑一轮（夜间窗口内直接短路），
 * 复用手动导入的完整链路（拉取 → externalKey 对账 → 落库 → 汇总常驻/截止闹钟自动刷新）。
 * 结果反馈：发现新增 → 高优先级通知；连续失败达阈值 → 一次提醒通知；其余静默，
 * 状态可在设置卡查看。
 */
class CanvasAutoImportWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FocusBookApplication ?: return Result.success()
        if (CanvasAutoImportPolicy.isNight(LocalTime.now().hour)) {
            Log.d(TAG, "night window, skip")
            return Result.success()
        }
        val config = CanvasImportConfig.load(app)
        if (!config.configured) {
            Log.d(TAG, "token not configured, skip")
            return Result.success()
        }
        val result = runCatching {
            app.container.canvasImportManager.import(recordManualImport = false)
        }
        result.onSuccess { r ->
            val summary = "新增 ${r.added} · 更新 ${r.updated}（共 ${r.total} 条未截止）"
            CanvasImportConfig.markAutoSuccess(app, summary)
            if (r.added > 0) {
                postNotification(app, "作业自动导入", "新增 ${r.added} 条作业（更新 ${r.updated}）")
            }
            Log.d(TAG, "imported: $summary")
        }.onFailure { error ->
            val reason = error.message ?: "未知错误"
            val count = CanvasImportConfig.markAutoFailure(app, reason)
            if (CanvasAutoImportPolicy.shouldNotifyFailure(count)) {
                postNotification(
                    app,
                    "作业自动导入失败（连续 $count 次）",
                    "$reason。请检查网络或 Canvas 密钥。"
                )
            }
            Log.d(TAG, "import failed #$count: $reason")
        }
        return Result.success()
    }

    private fun postNotification(context: Context, title: String, content: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "作业自动导入", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val contentPi = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, "calendar")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(Notification.BigTextStyle().bigText(content))
            .setContentIntent(contentPi)
            .setAutoCancel(true)
        nm.notify(NotificationIds.CANVAS_AUTO_IMPORT, builder.build())
    }

    companion object {
        private const val TAG = "CanvasAutoImport"
        private const val CHANNEL_ID = "canvas_auto_import"
        // 与其他 ComposeShellActivity PendingIntent 的 requestCode 区分开（filterEquals 不看 extras）
        private const val REQUEST_CODE = 904
    }
}
