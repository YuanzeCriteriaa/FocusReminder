package com.example.focusreminder.focustimer.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.focustimer.data.FocusTimerConfig
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.FocusTimerRuntimeState
import com.example.focusreminder.focustimer.data.PauseKind
import com.example.focusreminder.focustimer.data.TimerPhase
import com.example.focusreminder.focustimer.data.TimerStatus
import com.example.focusreminder.focustimer.data.TimerTrack

/**
 * 专注计时通知（v2.15.0）：
 * - [CHANNEL_ONGOING_ID]「专注计时常驻」（LOW，id=92_001）：原生 Chronometer 计时 + 快捷按钮。
 * - [CHANNEL_DONE_ID]「专注到点提醒」（HIGH，id=92_002 / 离开提醒 id=92_003）：到点与切出提醒，豁免免扰时段。
 * 两者均受 PageDisplayConfig.Page.FOCUS「隐藏·静默」闸门控制，且不进 isStrongReminderId。
 * 注意：渠道显示名在 Android 系统层一经创建即固化，发布后勿改。
 */
object FocusTimerNotification {

    const val CHANNEL_ONGOING_ID = "focus_timer_ongoing"
    const val CHANNEL_ONGOING_NAME = "专注计时常驻"

    const val CHANNEL_DONE_ID = "focus_timer_done"
    const val CHANNEL_DONE_NAME = "专注到点提醒"

    private const val RC_OPEN = 92_010
    private const val RC_PAUSE = 92_011
    private const val RC_RESUME = 92_012
    private const val RC_FINISH = 92_013
    private const val RC_SKIP_BREAK = 92_014
    private const val RC_START_FROM_RES = 92_015

    fun postOngoing(
        context: Context,
        state: FocusTimerRuntimeState,
        config: FocusTimerConfig,
        nowMillis: Long
    ) {
        if (state.status == TimerStatus.IDLE || state.status.isPendingVerdict) {
            cancelOngoing(context)
            return
        }
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.FOCUS)) {
            cancelOngoing(context)
            return
        }
        ensureChannels(context)

        val openPi = openFocusPendingIntent(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(openPi)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        when (state.status) {
            TimerStatus.RESERVING -> {
                builder.setContentTitle("预约倒计时 · ${state.chainName?.ifBlank { "专注链" } ?: "专注链"}")
                    .setContentText("请在倒计时结束前开始专注")
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setWhen(state.reservationEndAtMillis)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    builder.setChronometerCountDown(true)
                }
                builder.addAction(
                    0,
                    "立即开始",
                    actionPendingIntent(context, FocusTimerReceiver.ACTION_START_FROM_RESERVATION, RC_START_FROM_RES)
                )
            }

            TimerStatus.RUNNING -> {
                val isCountdown = FocusTimerLogic.isCountdown(state)
                val baseWhen = FocusTimerLogic.chronometerWhenMillis(state, nowMillis)
                val title = when (state.phase) {
                    TimerPhase.FOCUS -> state.displayTitle()
                    TimerPhase.SHORT_BREAK -> "短休息"
                    TimerPhase.LONG_BREAK -> "长休息"
                }
                val subtitle = when {
                    state.phase.isBreak -> "休息倒计时中"
                    state.isScout -> "侦查倒计时中"
                    state.track == TimerTrack.CHAIN && isCountdown -> "专注链倒计时中"
                    state.track == TimerTrack.CHAIN -> "专注链正计时中"
                    isCountdown -> "专注倒计时中"
                    else -> "正计时进行中"
                }
                builder.setContentTitle(title)
                    .setContentText(subtitle)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setWhen(baseWhen)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    builder.setChronometerCountDown(isCountdown)
                }
                if (state.phase.isBreak) {
                    builder.addAction(0, "暂停", actionPendingIntent(context, FocusTimerReceiver.ACTION_PAUSE, RC_PAUSE))
                    builder.addAction(0, "跳过休息", actionPendingIntent(context, FocusTimerReceiver.ACTION_SKIP_BREAK, RC_SKIP_BREAK))
                } else if (state.track == TimerTrack.CHAIN && !state.isScout && state.strictDiscipline) {
                    // 严格纪律模式下隐藏暂停与静默结束，防止在通知栏绕过「下必为例」裁决
                    builder.addAction(0, "打开/处理", openPi)
                } else {
                    builder.addAction(0, "暂停", actionPendingIntent(context, FocusTimerReceiver.ACTION_PAUSE, RC_PAUSE))
                    builder.addAction(0, "结束", actionPendingIntent(context, FocusTimerReceiver.ACTION_FINISH, RC_FINISH))
                }
            }

            TimerStatus.PAUSED -> {
                val isCountdown = FocusTimerLogic.isCountdown(state)
                val phaseTitle = when (state.phase) {
                    TimerPhase.FOCUS -> state.displayTitle()
                    TimerPhase.SHORT_BREAK -> "短休息"
                    TimerPhase.LONG_BREAK -> "长休息"
                }
                builder.setContentTitle("$phaseTitle · 已暂停")
                val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(state, config)
                if (timeoutAt != null && timeoutAt > nowMillis) {
                    val hint = if (state.pauseKind == PauseKind.AUTO) {
                        "已自动暂停 · 返回允许应用或锁屏自动继续"
                    } else {
                        "暂停缓冲中 · 超时将触发裁决"
                    }
                    builder.setContentText(hint)
                        .setShowWhen(true)
                        .setUsesChronometer(true)
                        .setWhen(timeoutAt)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        builder.setChronometerCountDown(true)
                    }
                } else {
                    val clockText = if (isCountdown) {
                        "剩余 ${FocusTimerLogic.formatClock(FocusTimerLogic.remainingMillis(state, nowMillis))}"
                    } else {
                        "已计时 ${FocusTimerLogic.formatElapsedClock(FocusTimerLogic.elapsedMillis(state, nowMillis))}"
                    }
                    val prefix = if (state.pauseKind == PauseKind.AUTO) "已自动暂停 · " else ""
                    builder.setContentText("$prefix$clockText")
                        .setShowWhen(false)
                        .setUsesChronometer(false)
                }

                if (state.phase.isBreak) {
                    builder.addAction(0, "继续", actionPendingIntent(context, FocusTimerReceiver.ACTION_RESUME, RC_RESUME))
                    builder.addAction(0, "跳过休息", actionPendingIntent(context, FocusTimerReceiver.ACTION_SKIP_BREAK, RC_SKIP_BREAK))
                } else if (state.track == TimerTrack.CHAIN && !state.isScout && state.strictDiscipline) {
                    builder.addAction(0, "继续", actionPendingIntent(context, FocusTimerReceiver.ACTION_RESUME, RC_RESUME))
                } else {
                    builder.addAction(0, "继续", actionPendingIntent(context, FocusTimerReceiver.ACTION_RESUME, RC_RESUME))
                    builder.addAction(0, "结束", actionPendingIntent(context, FocusTimerReceiver.ACTION_FINISH, RC_FINISH))
                }
            }

            else -> Unit
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(
                NotificationIds.FOCUS_TIMER_ONGOING,
                builder.build()
            )
        }
    }

    fun postDone(context: Context, title: String, body: String) {
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.FOCUS)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openFocusPendingIntent(context))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(false)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(
                NotificationIds.FOCUS_TIMER_DONE,
                notification
            )
        }
    }

    /** 切出允许范围或自动暂停时的即时提醒（复用 focus_timer_done 渠道，不新增固化渠道）。 */
    fun postLeaveAlert(context: Context, title: String, body: String) {
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.FOCUS)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openFocusPendingIntent(context))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(false)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(
                NotificationIds.FOCUS_TIMER_LEAVE_ALERT,
                notification
            )
        }
    }

    fun cancelOngoing(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NotificationIds.FOCUS_TIMER_ONGOING) }
    }

    fun cancelDone(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NotificationIds.FOCUS_TIMER_DONE) }
    }

    fun cancelLeaveAlert(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NotificationIds.FOCUS_TIMER_LEAVE_ALERT) }
    }

    fun cancelAll(context: Context) {
        cancelOngoing(context)
        cancelDone(context)
        cancelLeaveAlert(context)
    }

    private fun openFocusPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "focusPlaceholder")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            RC_OPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, FocusTimerReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ONGOING_ID,
                CHANNEL_ONGOING_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "专注、休息或预约进行中显示的常驻计时通知"
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DONE_ID,
                CHANNEL_DONE_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "专注到点、预约超时与离开专注范围的提醒"
            }
        )
    }
}
