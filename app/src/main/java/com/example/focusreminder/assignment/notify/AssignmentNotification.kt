package com.example.focusreminder.assignment.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.assignment.data.AssignmentLogic
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.StickyRepostReceiver

/**
 * 作业通知（v2.9.9）。两条线：
 * - 汇总常驻（固定 id 200_001，IMPORTANCE_LOW）：有「未完成且未过期」作业时一直挂在
 *   通知栏，展开逐行显示作业名+截止；划掉经 StickyRepostReceiver 重发；进 APP 不撤。
 * - 截止强提醒（按作业 id 分段 200_100+，IMPORTANCE_HIGH）：截止到点撤常驻、响一次，
 *   进 APP 统一清理（登记在 isStrongReminderId）。
 */
object AssignmentNotification {

    const val CHANNEL_PERSISTENT = "assignment_persistent"
    const val CHANNEL_DUE = "assignment_due"

    /** 依据汇总模型刷新常驻通知：pendingCount=0 时撤掉。 */
    fun refreshSummary(context: Context, model: AssignmentLogic.SummaryModel) {
        ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (model.pendingCount == 0 || model.headline == null) {
            manager.cancel(NotificationIds.ASSIGNMENT_SUMMARY)
            return
        }
        // BigTextStyle：长行自动折行不截断，全部明细行一次性展示
        val bigText = model.rows.joinToString("\n") { it.text }
        val notification = NotificationCompat.Builder(context, CHANNEL_PERSISTENT)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("作业·截止")
            .setContentText(model.headline)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openIntent(context))
            .build()
        notification.deleteIntent = StickyRepostReceiver.deleteIntent(
            context,
            StickyRepostReceiver.ACTION_REPOST_ASSIGNMENT,
            NotificationIds.ASSIGNMENT_SUMMARY
        )
        try {
            manager.notify(NotificationIds.ASSIGNMENT_SUMMARY, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    /** 截止到点的一次性强提醒（横幅响铃，可划掉，进 APP 统一清理）。 */
    fun postDueAlert(context: Context, assignment: AssignmentEntity) {
        // 作业随日历页：日历页「隐藏·静默」时到点不弹；常驻汇总（refreshSummary）豁免照发。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
        // v2.11.0 通知规则：作业到点弹总开关关=停发（常驻汇总 refreshSummary 不拦）。
        if (!NotificationRules.load(context).assignmentDue) return
        ensureChannels(context)
        val notificationId = NotificationIds.assignmentDueNotificationId(assignment.id)
        val coursePrefix = assignment.course?.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
        val notification = NotificationCompat.Builder(context, CHANNEL_DUE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("作业已截止：${assignment.title}")
            .setContentText("${coursePrefix}截止 ${AssignmentLogic.formatDue(assignment.dueAt)}，去日历页处理")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${coursePrefix}截止 ${AssignmentLogic.formatDue(assignment.dueAt)}，去日历页处理")
            )
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context))
            .build()
        try {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    fun cancelDueAlert(context: Context, assignmentId: Long) {
        NotificationManagerCompat.from(context)
            .cancel(NotificationIds.assignmentDueNotificationId(assignmentId))
    }

    /** 划掉汇总后的重发：委托仓库按「作业+截止」双源重建（无未完成条目则不恢复）。 */
    suspend fun repostSummary(context: Context) {
        val app = context.applicationContext as? com.example.focusreminder.FocusBookApplication ?: return
        app.container.assignmentRepository.refreshSummary()
    }

    private fun openIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, "calendar")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PERSISTENT, "作业常驻提醒", NotificationManager.IMPORTANCE_LOW).apply {
                description = "未完成作业的汇总常驻通知，截止前一直保留在通知栏"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DUE, "作业截止提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "作业截止到点的一次性强提醒"
            }
        )
    }
}
