package com.example.focusreminder.assignment.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.assignment.data.AssignmentLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 作业截止闹钟接收器（v2.9.9）。截止到点：撤汇总常驻中的该作业（刷新汇总）、
 * 弹一次强提醒。仅显式投递（exported=false）。
 */
class AssignmentReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DUE) return
        val app = context.applicationContext as? FocusBookApplication ?: return
        val assignmentId = intent.getLongExtra(EXTRA_ASSIGNMENT_ID, -1L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = app.container.assignmentRepository
                val assignment = repository.find(assignmentId) ?: return@launch
                if (assignment.completedAt == null) {
                    AssignmentNotification.postDueAlert(context, assignment)
                }
                repository.refreshSummary()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DUE = "com.example.focusreminder.assignment.ACTION_DUE"
        const val EXTRA_ASSIGNMENT_ID = "assignment_id"

        fun duePendingIntent(context: Context, assignmentId: Long): PendingIntent {
            val intent = Intent(context, AssignmentReceiver::class.java).apply {
                action = ACTION_DUE
                putExtra(EXTRA_ASSIGNMENT_ID, assignmentId)
            }
            return PendingIntent.getBroadcast(
                context,
                assignmentId.toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
