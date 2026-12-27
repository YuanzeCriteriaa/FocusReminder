package com.example.focusreminder.focustimer.data

import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import java.time.LocalDate

enum class TimerTrack {
    CHAIN,
    FREE;

    fun toEntityTrack(): String = when (this) {
        CHAIN -> FocusTimerSessionEntity.TRACK_CHAIN
        FREE -> FocusTimerSessionEntity.TRACK_FREE
    }
}

enum class TimerMode {
    POMODORO,
    STOPWATCH;

    fun toEntityMode(): String = when (this) {
        POMODORO -> FocusTimerSessionEntity.MODE_POMODORO
        STOPWATCH -> FocusTimerSessionEntity.MODE_STOPWATCH
    }

    companion object {
        fun fromEntityMode(raw: String?): TimerMode =
            if (raw == FocusTimerSessionEntity.MODE_STOPWATCH) STOPWATCH else POMODORO
    }
}

enum class TimerPhase {
    FOCUS,
    SHORT_BREAK,
    LONG_BREAK;

    val isBreak: Boolean get() = this != FOCUS
}

enum class TimerStatus {
    IDLE,
    RESERVING,
    RUNNING,
    PAUSED,
    PENDING_MAIN_VERDICT,
    PENDING_AUX_VERDICT;

    val isActiveOrPending: Boolean get() = this != IDLE
    val isPendingVerdict: Boolean
        get() = this == PENDING_MAIN_VERDICT || this == PENDING_AUX_VERDICT
}

enum class PauseKind {
    NONE,
    AUTO,
    MANUAL
}

enum class VerdictTrigger {
    EARLY_FINISH,
    ABANDON,
    PAUSE_TIMEOUT,
    RESERVATION_TIMEOUT,
    RESERVATION_CANCEL
}

enum class AppMonitorMode {
    WHITELIST,
    BLACKLIST
}

data class FocusTimerConfig(
    val lastTrack: TimerTrack = TimerTrack.CHAIN,
    val selectedCheckinGoalId: Long? = null,
    val freeNoCheckin: Boolean = false,
    val freeMode: TimerMode = TimerMode.POMODORO,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val roundsBeforeLongBreak: Int = 4,
    val breakEnabled: Boolean = true,
    val autoContinue: Boolean = false,
    val scoutMinutes: Int = 5,
    val reservationMinutes: Int = 15,
    val singlePauseLimitMinutes: Int = 3,
    val roundPauseLimitMinutes: Int = 15,
    /** 联动监控预设 ID；null 表示不联动。 */
    val linkedPresetId: String? = null,
    val keepScreenOn: Boolean = false,
    /** 专注链开始前是否弹出「就位确认」；使用可空布尔避免 Gson 读取旧版 JSON 时把缺失字段反序列化为 false。 */
    val chainReadyConfirmEnabled: Boolean? = true,
    val freeReadyConfirmEnabled: Boolean = false,
    val chainAutoMonitorEnabled: Boolean = true,
    val freeAutoMonitorEnabled: Boolean = false,
    val monitorMode: AppMonitorMode = AppMonitorMode.WHITELIST,
    val whitelistPackages: List<String> = emptyList(),
    val whitelistLabels: Map<String, String> = emptyMap(),
    val emptyWhitelistPrompted: Boolean = false,
    /** 导图是否隐藏已完成分支（v2.18.0，折叠态与全屏态同步，跨链持久化）。 */
    val hideCompletedNodes: Boolean = false
) {
    fun effective(): FocusTimerConfig {
        val single = singlePauseLimitMinutes.coerceIn(1, 30)
        val round = roundPauseLimitMinutes.coerceIn(single, 60)
        return copy(
            lastTrack = safeOrDefault(lastTrack, TimerTrack.CHAIN),
            freeMode = safeOrDefault(freeMode, TimerMode.POMODORO),
            focusMinutes = focusMinutes.coerceIn(1, 240),
            shortBreakMinutes = shortBreakMinutes.coerceIn(1, 60),
            longBreakMinutes = longBreakMinutes.coerceIn(1, 120),
            roundsBeforeLongBreak = roundsBeforeLongBreak.coerceIn(2, 12),
            scoutMinutes = (if (scoutMinutes <= 0) 5 else scoutMinutes).coerceIn(1, 15),
            reservationMinutes = reservationMinutes.coerceIn(5, 30),
            singlePauseLimitMinutes = single,
            roundPauseLimitMinutes = round,
            linkedPresetId = linkedPresetId?.trim()?.takeIf { it.isNotEmpty() },
            monitorMode = safeOrDefault(monitorMode, AppMonitorMode.WHITELIST),
            whitelistPackages = safeOrDefault(whitelistPackages, emptyList())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct(),
            whitelistLabels = safeOrDefault(whitelistLabels, emptyMap())
        )
    }

    val isChainReadyConfirmEnabled: Boolean
        get() = chainReadyConfirmEnabled ?: true

    fun isReadyConfirmEnabledFor(track: TimerTrack): Boolean = when (track) {
        TimerTrack.CHAIN -> isChainReadyConfirmEnabled
        TimerTrack.FREE -> freeReadyConfirmEnabled
    }

    fun isAutoMonitorEnabledFor(track: TimerTrack): Boolean = when (track) {
        TimerTrack.CHAIN -> chainAutoMonitorEnabled
        TimerTrack.FREE -> freeAutoMonitorEnabled
    }
}

data class FocusLinkedItem(
    val type: String,
    val id: Long,
    val title: String,
    val subtitle: String? = null
) {
    fun typeLabel(): String = typeLabelFor(type)

    val supportsCheckIn: Boolean
        get() = type == FocusTimerSessionEntity.LINK_TASK ||
            type == FocusTimerSessionEntity.LINK_TODO ||
            type == FocusTimerSessionEntity.LINK_ASSIGNMENT

    companion object {
        fun typeLabelFor(type: String?): String = when (type) {
            FocusTimerSessionEntity.LINK_EVENT -> "日程"
            FocusTimerSessionEntity.LINK_TASK -> "截止"
            FocusTimerSessionEntity.LINK_TODO -> "待办"
            FocusTimerSessionEntity.LINK_ASSIGNMENT -> "作业"
            else -> "事项"
        }
    }
}

/**
 * 持久化运行态（SharedPreferences + Gson），用于杀进程/重启后恢复计时、预约、裁决与预设归属。
 */
data class FocusTimerRuntimeState(
    val status: TimerStatus = TimerStatus.IDLE,
    val track: TimerTrack = TimerTrack.CHAIN,
    val mode: TimerMode = TimerMode.POMODORO,
    val phase: TimerPhase = TimerPhase.FOCUS,
    /** 是否为轻量侦查任务（不计入主链 #N、不触发裁决、不切预设、不启用自动暂停）。 */
    val isScout: Boolean = false,
    val chainId: Long? = null,
    val chainName: String? = null,
    /** 当前专注的导图节点 ID 与标题（v2.18.0，可空）。 */
    val nodeId: Long? = null,
    val nodeTitle: String? = null,
    /** 本轮是否启用「下必为例」严格纪律约束（v2.18.0 默认关）。 */
    val strictDiscipline: Boolean = false,
    val checkinGoalIds: List<Long> = emptyList(),
    val startedAtMillis: Long = 0L,
    val accumulatedMillis: Long = 0L,
    val segmentStartedAtMillis: Long = 0L,
    val targetDurationMillis: Long = 0L,
    val reservationStartedAtMillis: Long = 0L,
    val reservationEndAtMillis: Long = 0L,
    val pausedAtMillis: Long = 0L,
    val pauseKind: PauseKind = PauseKind.NONE,
    val pauseReasonPkg: String? = null,
    val totalPausedMillisInRound: Long = 0L,
    /** 切出允许范围的起始时刻，用于 15 秒宽限与回溯扣除；0 表示当前在允许范围内。 */
    val leaveStartedAtMillis: Long = 0L,
    val leavePackageName: String? = null,
    val completedFocusRounds: Int = 0,
    val pendingBreakPhase: TimerPhase? = null,
    val verdictTrigger: VerdictTrigger? = null,
    val verdictDetail: String? = null,
    val label: String? = null,
    val linkedType: String? = null,
    val linkedId: Long? = null,
    val linkedTitle: String? = null,
    /** 本次专注是否真正接管了监控预设（课表优先场景下为 false）。 */
    val presetOwnedByTimer: Boolean = false,
    val previousPresetId: String? = null,
    /** 本轮开始时锁定的联动预设 ID，供休息/手动暂停结束后恢复切换。 */
    val sessionLinkedPresetId: String? = null
) {
    fun sanitized(): FocusTimerRuntimeState = copy(
        status = safeOrDefault(status, TimerStatus.IDLE),
        track = safeOrDefault(track, TimerTrack.FREE),
        mode = safeOrDefault(mode, TimerMode.POMODORO),
        phase = safeOrDefault(phase, TimerPhase.FOCUS),
        checkinGoalIds = safeOrDefault(checkinGoalIds, emptyList()),
        pauseKind = safeOrDefault(pauseKind, PauseKind.NONE)
    )

    fun displayTitle(): String =
        linkedTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: label?.trim()?.takeIf { it.isNotEmpty() }
            ?: nodeTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (track == TimerTrack.CHAIN) chainName?.takeIf { it.isNotBlank() } ?: "专注链" else "专注"

    fun hasCheckInTarget(): Boolean =
        linkedId != null && !linkedTitle.isNullOrBlank() && (
            linkedType == FocusTimerSessionEntity.LINK_TASK ||
                linkedType == FocusTimerSessionEntity.LINK_TODO ||
                linkedType == FocusTimerSessionEntity.LINK_ASSIGNMENT
            )

    fun toLinkedItem(): FocusLinkedItem? {
        val type = linkedType ?: return null
        val id = linkedId ?: return null
        val title = linkedTitle?.takeIf { it.isNotBlank() } ?: return null
        return FocusLinkedItem(type = type, id = id, title = title)
    }
}

data class PendingCheckInPrompt(
    val linkedType: String,
    val linkedId: Long,
    val linkedTitle: String
)

data class PendingReflectionPrompt(
    val sessionId: Long,
    val title: String,
    val durationMinutes: Long,
    val switchSubjectHint: String? = null,
    val checkInPrompt: PendingCheckInPrompt? = null,
    /** v2.18.0：若来自专注链节点，弹窗支持顺手标记本节已完成并顺位推进。 */
    val chainId: Long? = null,
    val nodeId: Long? = null,
    val nodeTitle: String? = null,
    val suggestCompleteNode: Boolean = false
)

data class PendingScoutDonePrompt(
    val track: TimerTrack = TimerTrack.CHAIN,
    val durationMinutes: Int = 5,
    /** v2.18.0：专注链侦查完成后可顺手挂出初始子节点或添加步骤。 */
    val chainId: Long? = null,
    val nodeId: Long? = null,
    val nodeTitle: String? = null
)

data class CheckinGoalProgress(
    val goal: FocusCheckinGoalEntity,
    val streakDays: Int,
    val todayMillis: Long,
    val todayCompleted: Boolean,
    /** 本周一至周日（长度 7）是否达标。 */
    val weekDaysCompleted: List<Boolean>
) {
    val targetMillis: Long get() = goal.dailyTargetMinutes * 60_000L
    val remainingMillis: Long get() = (targetMillis - todayMillis).coerceAtLeast(0L)
}

data class FocusTimerDailyTotal(
    val date: LocalDate,
    val millis: Long,
    val count: Int
)

data class FocusTimerLabelTotal(
    val title: String,
    val millis: Long,
    val count: Int
)

data class FocusTimerStatsData(
    val totalMillis: Long = 0L,
    val completedCount: Int = 0,
    val dayCount: Int = 1,
    val todayMillis: Long = 0L,
    val yesterdayMillis: Long = 0L,
    val currentStreakDays: Int = 0,
    val dailyTotals: List<FocusTimerDailyTotal> = emptyList(),
    val labelTotals: List<FocusTimerLabelTotal> = emptyList()
)

/** 防止 Gson 反序列化旧版缺失字段时把 Kotlin 非空属性注入 null。 */
private fun <T> safeOrDefault(value: T?, fallback: T): T = value ?: fallback
