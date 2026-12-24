package com.example.focusreminder.focustimer.data

import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 专注计时器纯逻辑层（无 Android 依赖，供 JUnit 单测覆盖）。
 */
object FocusTimerLogic {

    /** 有效专注阈值：满 1 分钟记已完成并入统计，不足 1 分钟丢弃。 */
    const val MIN_VALID_FOCUS_MILLIS = 60_000L

    /** 切出允许范围防误触宽限：满 15 秒自动暂停并回溯扣除这 15 秒。 */
    const val LEAVE_GRACE_MILLIS = 15_000L

    /** 后台超期宽限：若距离预期到点超过 5 分钟（如关机/深度休眠），不自动连贯下一阶段，防凭空捏造多轮记录。 */
    const val AUTO_CONTINUE_GRACE_MILLIS = 5 * 60_000L

    val QUICK_FOCUS_MINUTES = listOf(15, 25, 45, 60)

    fun encodeGoalIds(ids: Collection<Long>): String? {
        val clean = ids.distinct().sorted()
        if (clean.isEmpty()) return null
        return clean.joinToString(prefix = "[", postfix = "]", separator = ",")
    }

    fun parseGoalIds(json: String?): List<Long> {
        if (json.isNullOrBlank()) return emptyList()
        val trimmed = json.trim().removePrefix("[").removeSuffix("]").trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()
    }

    fun isCountdown(state: FocusTimerRuntimeState): Boolean =
        state.phase.isBreak || state.mode == TimerMode.POMODORO

    fun elapsedMillis(state: FocusTimerRuntimeState, nowMillis: Long): Long = when (state.status) {
        TimerStatus.IDLE, TimerStatus.RESERVING -> 0L
        TimerStatus.PAUSED, TimerStatus.PENDING_MAIN_VERDICT, TimerStatus.PENDING_AUX_VERDICT ->
            state.accumulatedMillis.coerceAtLeast(0L)
        TimerStatus.RUNNING -> {
            val delta = if (state.segmentStartedAtMillis > 0L) {
                (nowMillis - state.segmentStartedAtMillis).coerceAtLeast(0L)
            } else {
                0L
            }
            (state.accumulatedMillis + delta).coerceAtLeast(0L)
        }
    }

    fun remainingMillis(state: FocusTimerRuntimeState, nowMillis: Long): Long = when (state.status) {
        TimerStatus.RESERVING -> (state.reservationEndAtMillis - nowMillis).coerceAtLeast(0L)
        else -> {
            if (!isCountdown(state)) 0L
            else (state.targetDurationMillis - elapsedMillis(state, nowMillis)).coerceAtLeast(0L)
        }
    }

    /** 运行中倒计时的预期到点时刻（wall-clock epochMillis）；非运行或正计时返回 null。 */
    fun expectedEndAtMillis(state: FocusTimerRuntimeState): Long? {
        if (state.status != TimerStatus.RUNNING || !isCountdown(state)) return null
        val left = (state.targetDurationMillis - state.accumulatedMillis).coerceAtLeast(0L)
        return state.segmentStartedAtMillis + left
    }

    /**
     * 专注链暂停超时时刻（受单次上限与整轮累计上限共同约束）。
     * 仅在启用严格纪律且 track == CHAIN && phase == FOCUS && status == PAUSED 时返回非空。
     */
    fun pauseTimeoutAtMillis(state: FocusTimerRuntimeState, config: FocusTimerConfig): Long? {
        if (state.isScout ||
            !state.strictDiscipline ||
            state.status != TimerStatus.PAUSED ||
            state.track != TimerTrack.CHAIN ||
            state.phase != TimerPhase.FOCUS
        ) {
            return null
        }
        val eff = config.effective()
        val singleLimit = eff.singlePauseLimitMinutes * 60_000L
        val roundLimit = eff.roundPauseLimitMinutes * 60_000L
        val roundLeft = (roundLimit - state.totalPausedMillisInRound).coerceAtLeast(0L)
        val allowed = minOf(singleLimit, roundLeft)
        return state.pausedAtMillis + allowed
    }

    /** 判断暂停超时是否由整轮累计上限触发（否则为单次上限）。 */
    fun isRoundPauseLimitExceeded(state: FocusTimerRuntimeState, config: FocusTimerConfig, nowMillis: Long): Boolean {
        val eff = config.effective()
        val currentPause = if (state.status == TimerStatus.PAUSED) {
            (nowMillis - state.pausedAtMillis).coerceAtLeast(0L)
        } else 0L
        return state.totalPausedMillisInRound + currentPause >= eff.roundPauseLimitMinutes * 60_000L
    }

    /** 计算下一次需要触发单一精确闹钟的时刻。 */
    fun nextAlarmAtMillis(state: FocusTimerRuntimeState, config: FocusTimerConfig): Long? = when (state.status) {
        TimerStatus.RESERVING -> state.reservationEndAtMillis.takeIf { it > 0L }
        TimerStatus.RUNNING -> {
            val endAt = expectedEndAtMillis(state)
            val leaveEnd = if (state.leaveStartedAtMillis > 0L) {
                state.leaveStartedAtMillis + LEAVE_GRACE_MILLIS
            } else null
            listOfNotNull(endAt, leaveEnd).minOrNull()
        }
        TimerStatus.PAUSED -> pauseTimeoutAtMillis(state, config)
        else -> null
    }

    /**
     * 供 NotificationCompat.Builder.setWhen(...) 使用的 wall-clock 基准时刻。
     */
    fun chronometerWhenMillis(state: FocusTimerRuntimeState, nowMillis: Long): Long = when {
        state.status == TimerStatus.RESERVING -> state.reservationEndAtMillis
        isCountdown(state) -> expectedEndAtMillis(state) ?: (nowMillis + remainingMillis(state, nowMillis))
        else -> nowMillis - elapsedMillis(state, nowMillis)
    }

    fun nextBreakPhase(completedRoundsAfterThis: Int, config: FocusTimerConfig): TimerPhase {
        val eff = config.effective()
        return if (completedRoundsAfterThis > 0 &&
            completedRoundsAfterThis % eff.roundsBeforeLongBreak == 0
        ) {
            TimerPhase.LONG_BREAK
        } else {
            TimerPhase.SHORT_BREAK
        }
    }

    fun phaseDurationMillis(phase: TimerPhase, config: FocusTimerConfig): Long {
        val eff = config.effective()
        return when (phase) {
            TimerPhase.FOCUS -> eff.focusMinutes * 60_000L
            TimerPhase.SHORT_BREAK -> eff.shortBreakMinutes * 60_000L
            TimerPhase.LONG_BREAK -> eff.longBreakMinutes * 60_000L
        }
    }

    /** 修复后的轮次展示计算：运行/暂停专注中或完全空闲显示当前将要完成的轮次；休息中/待休息中显示刚完成的轮次。 */
    fun displayRoundInCycle(
        status: TimerStatus,
        phase: TimerPhase,
        completedFocusRounds: Int,
        pendingBreakPhase: TimerPhase?,
        roundsBeforeLongBreak: Int
    ): Int {
        val rounds = roundsBeforeLongBreak.coerceAtLeast(1)
        val inBreakOrWaiting = phase.isBreak || (status == TimerStatus.IDLE && pendingBreakPhase != null)
        return if (inBreakOrWaiting) {
            val rem = completedFocusRounds % rounds
            if (rem == 0 && completedFocusRounds > 0) rounds else rem.coerceAtLeast(1)
        } else {
            (completedFocusRounds % rounds) + 1
        }
    }

    /** 提前结束分类：满 1 分钟返回 COMPLETED，否则返回 null（丢弃不入库）。 */
    fun classifyEarlyFinish(elapsedMillis: Long): String? =
        if (elapsedMillis >= MIN_VALID_FOCUS_MILLIS) {
            FocusTimerSessionEntity.STATUS_COMPLETED
        } else {
            null
        }

    /**
     * 判断当前前台应用是否属于允许范围。
     * - 息屏/锁屏、本应用本身、桌面（Launcher）、null 均放行。
     * - WHITELIST：仅白名单内放行。
     * - BLACKLIST：仅当前生效监控预设的启用规则包名禁止，其余放行。
     */
    fun isForegroundAllowed(
        packageName: String?,
        selfPackage: String,
        launcherPackages: Set<String>,
        isScreenOffOrLocked: Boolean,
        monitorMode: AppMonitorMode,
        whitelistPackages: Set<String>,
        blacklistPackages: Set<String>
    ): Boolean {
        if (isScreenOffOrLocked) return true
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return true
        if (pkg == selfPackage || pkg in launcherPackages) return true
        return when (monitorMode) {
            AppMonitorMode.WHITELIST -> pkg in whitelistPackages
            AppMonitorMode.BLACKLIST -> pkg !in blacklistPackages
        }
    }

    data class CompletionOutcome(
        val nextState: FocusTimerRuntimeState,
        val completedFocusSession: FocusTimerSessionEntity? = null,
        val checkInPrompt: PendingCheckInPrompt? = null,
        val finishedPhase: TimerPhase? = null,
        val autoStartedNextPhase: TimerPhase? = null,
        val scoutCompleted: Boolean = false
    )

    /**
     * 若当前处于运行中倒计时且已到达或超过预期结束时刻，结算这一阶段。
     * 未到期返回 null。
     */
    fun settleIfExpired(
        state: FocusTimerRuntimeState,
        config: FocusTimerConfig,
        nowMillis: Long,
        nextChainIndex: Int? = null
    ): CompletionOutcome? {
        val endAt = expectedEndAtMillis(state) ?: return null
        if (nowMillis < endAt) return null

        val eff = config.effective()
        val overdue = nowMillis - endAt
        val allowAutoContinue = eff.autoContinue && overdue <= AUTO_CONTINUE_GRACE_MILLIS

        return if (state.phase == TimerPhase.FOCUS) {
            if (state.isScout) {
                val isChainScout = state.track == TimerTrack.CHAIN
                val scoutSession = FocusTimerSessionEntity(
                    chainId = if (isChainScout) state.chainId else null,
                    nodeId = if (isChainScout) state.nodeId else null,
                    checkinGoalIdsJson = if (state.track == TimerTrack.FREE) encodeGoalIds(state.checkinGoalIds) else null,
                    trackType = FocusTimerSessionEntity.TRACK_FREE,
                    mode = FocusTimerSessionEntity.MODE_POMODORO,
                    status = FocusTimerSessionEntity.STATUS_COMPLETED,
                    label = state.label?.trim()?.takeIf { it.isNotEmpty() }
                        ?: state.nodeTitle?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "侦查任务",
                    linkedType = state.linkedType,
                    linkedId = state.linkedId,
                    linkedTitle = state.linkedTitle,
                    chainIndex = null,
                    chainBroken = false,
                    plannedDurationMillis = state.targetDurationMillis,
                    actualDurationMillis = state.targetDurationMillis,
                    startedAt = if (state.startedAtMillis > 0L) state.startedAtMillis else endAt - state.targetDurationMillis,
                    endedAt = endAt,
                    createdAt = nowMillis
                )
                return CompletionOutcome(
                    nextState = FocusTimerRuntimeState(
                        track = state.track,
                        completedFocusRounds = state.completedFocusRounds
                    ),
                    completedFocusSession = scoutSession,
                    checkInPrompt = null,
                    finishedPhase = TimerPhase.FOCUS,
                    scoutCompleted = true
                )
            }
            val session = FocusTimerSessionEntity(
                chainId = state.chainId,
                nodeId = state.nodeId,
                checkinGoalIdsJson = encodeGoalIds(state.checkinGoalIds),
                trackType = state.track.toEntityTrack(),
                mode = state.mode.toEntityMode(),
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = state.label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: state.nodeTitle?.trim()?.takeIf { it.isNotEmpty() },
                linkedType = state.linkedType,
                linkedId = state.linkedId,
                linkedTitle = state.linkedTitle,
                chainIndex = if (state.track == TimerTrack.CHAIN) nextChainIndex else null,
                chainBroken = false,
                plannedDurationMillis = state.targetDurationMillis,
                actualDurationMillis = state.targetDurationMillis,
                startedAt = if (state.startedAtMillis > 0L) state.startedAtMillis else endAt - state.targetDurationMillis,
                endedAt = endAt,
                createdAt = nowMillis
            )
            val prompt = if (state.hasCheckInTarget()) {
                PendingCheckInPrompt(
                    linkedType = state.linkedType!!,
                    linkedId = state.linkedId!!,
                    linkedTitle = state.linkedTitle!!
                )
            } else {
                null
            }
            val nextRounds = state.completedFocusRounds + 1
            if (eff.breakEnabled) {
                val breakPhase = nextBreakPhase(nextRounds, eff)
                val breakDuration = phaseDurationMillis(breakPhase, eff)
                if (allowAutoContinue) {
                    val runningBreak = state.copy(
                        status = TimerStatus.RUNNING,
                        phase = breakPhase,
                        startedAtMillis = nowMillis,
                        accumulatedMillis = 0L,
                        segmentStartedAtMillis = nowMillis,
                        targetDurationMillis = breakDuration,
                        pausedAtMillis = 0L,
                        pauseKind = PauseKind.NONE,
                        pauseReasonPkg = null,
                        totalPausedMillisInRound = 0L,
                        leaveStartedAtMillis = 0L,
                        leavePackageName = null,
                        completedFocusRounds = nextRounds,
                        pendingBreakPhase = null
                    )
                    CompletionOutcome(
                        nextState = runningBreak,
                        completedFocusSession = session,
                        checkInPrompt = prompt,
                        finishedPhase = TimerPhase.FOCUS,
                        autoStartedNextPhase = breakPhase
                    )
                } else {
                    val waitingBreak = state.copy(
                        status = TimerStatus.IDLE,
                        phase = TimerPhase.FOCUS,
                        startedAtMillis = 0L,
                        accumulatedMillis = 0L,
                        segmentStartedAtMillis = 0L,
                        targetDurationMillis = 0L,
                        pausedAtMillis = 0L,
                        pauseKind = PauseKind.NONE,
                        pauseReasonPkg = null,
                        totalPausedMillisInRound = 0L,
                        leaveStartedAtMillis = 0L,
                        leavePackageName = null,
                        completedFocusRounds = nextRounds,
                        pendingBreakPhase = breakPhase
                    )
                    CompletionOutcome(
                        nextState = waitingBreak,
                        completedFocusSession = session,
                        checkInPrompt = prompt,
                        finishedPhase = TimerPhase.FOCUS
                    )
                }
            } else {
                val idle = FocusTimerRuntimeState(
                    track = state.track,
                    completedFocusRounds = nextRounds
                )
                CompletionOutcome(
                    nextState = idle,
                    completedFocusSession = session,
                    checkInPrompt = prompt,
                    finishedPhase = TimerPhase.FOCUS
                )
            }
        } else {
            val finishedBreak = state.phase
            val resetRounds = if (finishedBreak == TimerPhase.LONG_BREAK) 0 else state.completedFocusRounds
            if (allowAutoContinue) {
                val nextMode = if (state.track == TimerTrack.CHAIN) state.mode else eff.freeMode
                val focusDuration = if (nextMode == TimerMode.POMODORO) {
                    if (state.track == TimerTrack.CHAIN && state.targetDurationMillis > 0L) {
                        eff.focusMinutes * 60_000L
                    } else {
                        eff.focusMinutes * 60_000L
                    }
                } else 0L
                val runningFocus = state.copy(
                    status = TimerStatus.RUNNING,
                    mode = nextMode,
                    phase = TimerPhase.FOCUS,
                    startedAtMillis = nowMillis,
                    accumulatedMillis = 0L,
                    segmentStartedAtMillis = nowMillis,
                    targetDurationMillis = focusDuration,
                    pausedAtMillis = 0L,
                    pauseKind = PauseKind.NONE,
                    pauseReasonPkg = null,
                    totalPausedMillisInRound = 0L,
                    leaveStartedAtMillis = 0L,
                    leavePackageName = null,
                    completedFocusRounds = resetRounds,
                    pendingBreakPhase = null
                )
                CompletionOutcome(
                    nextState = runningFocus,
                    finishedPhase = finishedBreak,
                    autoStartedNextPhase = TimerPhase.FOCUS
                )
            } else {
                val idle = state.copy(
                    status = TimerStatus.IDLE,
                    phase = TimerPhase.FOCUS,
                    startedAtMillis = 0L,
                    accumulatedMillis = 0L,
                    segmentStartedAtMillis = 0L,
                    targetDurationMillis = 0L,
                    pausedAtMillis = 0L,
                    pauseKind = PauseKind.NONE,
                    pauseReasonPkg = null,
                    totalPausedMillisInRound = 0L,
                    leaveStartedAtMillis = 0L,
                    leavePackageName = null,
                    completedFocusRounds = resetRounds,
                    pendingBreakPhase = null
                )
                CompletionOutcome(
                    nextState = idle,
                    finishedPhase = finishedBreak
                )
            }
        }
    }

    fun formatClock(millis: Long): String {
        val totalSec = (millis.coerceAtLeast(0L) + 999L) / 1000L
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatElapsedClock(millis: Long): String {
        val totalSec = millis.coerceAtLeast(0L) / 1000L
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /** 计算每条每日打卡项的连胜天数、今日累计与本周 7 天点阵。 */
    fun computeCheckinProgress(
        goals: List<FocusCheckinGoalEntity>,
        sessions: List<FocusTimerSessionEntity>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<CheckinGoalProgress> {
        val completed = sessions.filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED }
        val byGoalDate = mutableMapOf<Long, MutableMap<LocalDate, Long>>()
        completed.forEach { s ->
            val goalIds = parseGoalIds(s.checkinGoalIdsJson)
            if (goalIds.isEmpty()) return@forEach
            val date = Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()
            goalIds.forEach { gid ->
                val map = byGoalDate.getOrPut(gid) { mutableMapOf() }
                map[date] = (map[date] ?: 0L) + s.actualDurationMillis
            }
        }
        val monday = today.with(DayOfWeek.MONDAY)
        return goals.map { goal ->
            val dateMap = byGoalDate[goal.id].orEmpty()
            val targetMillis = goal.dailyTargetMinutes.coerceAtLeast(1) * 60_000L
            fun done(d: LocalDate): Boolean = (dateMap[d] ?: 0L) >= targetMillis
            val todayDone = done(today)
            var streak = 0
            var cursor = if (todayDone) today else today.minusDays(1)
            while (done(cursor)) {
                streak++
                cursor = cursor.minusDays(1)
            }
            val week = (0..6).map { offset -> done(monday.plusDays(offset.toLong())) }
            CheckinGoalProgress(
                goal = goal,
                streakDays = streak,
                todayMillis = dateMap[today] ?: 0L,
                todayCompleted = todayDone,
                weekDaysCompleted = week
            )
        }
    }

    /** 计算全局连续专注天数（任意已完成记录 ≥1 分钟即算当天有专注）。 */
    fun computeOverallStreakDays(
        sessions: List<FocusTimerSessionEntity>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int {
        val completedDates = sessions
            .asSequence()
            .filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED && it.actualDurationMillis >= MIN_VALID_FOCUS_MILLIS }
            .map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            .toSet()
        if (completedDates.isEmpty()) return 0
        var streak = 0
        var cursor = if (today in completedDates) today else today.minusDays(1)
        while (cursor in completedDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** 聚合统计页「专注」视图数据：仅计入 status == COMPLETED 的记录（按记录去重，多打卡不重复计入总时长）。 */
    fun aggregateStats(
        sessions: List<FocusTimerSessionEntity>,
        startDate: LocalDate,
        endDate: LocalDate,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): FocusTimerStatsData {
        val completed = sessions.filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED }
        val dayCount = (ChronoUnit.DAYS.between(startDate, endDate) + 1).toInt().coerceAtLeast(1)

        val byDateMillis = mutableMapOf<LocalDate, Long>()
        val byDateCount = mutableMapOf<LocalDate, Int>()
        val byLabelMillis = mutableMapOf<String, Long>()
        val byLabelCount = mutableMapOf<String, Int>()

        var totalMillis = 0L
        var completedCount = 0
        var todayMillis = 0L
        var yesterdayMillis = 0L
        val yesterday = today.minusDays(1)

        completed.forEach { s ->
            val date = Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()
            if (date == today) todayMillis += s.actualDurationMillis
            if (date == yesterday) yesterdayMillis += s.actualDurationMillis
            if (!date.isBefore(startDate) && !date.isAfter(endDate)) {
                totalMillis += s.actualDurationMillis
                completedCount++
                byDateMillis[date] = (byDateMillis[date] ?: 0L) + s.actualDurationMillis
                byDateCount[date] = (byDateCount[date] ?: 0) + 1
                val key = s.displayTitle()
                byLabelMillis[key] = (byLabelMillis[key] ?: 0L) + s.actualDurationMillis
                byLabelCount[key] = (byLabelCount[key] ?: 0) + 1
            }
        }

        val dailyTotals = (0 until dayCount).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            FocusTimerDailyTotal(
                date = d,
                millis = byDateMillis[d] ?: 0L,
                count = byDateCount[d] ?: 0
            )
        }
        val labelTotals = byLabelMillis.entries
            .sortedByDescending { it.value }
            .map { (title, millis) ->
                FocusTimerLabelTotal(
                    title = title,
                    millis = millis,
                    count = byLabelCount[title] ?: 0
                )
            }

        return FocusTimerStatsData(
            totalMillis = totalMillis,
            completedCount = completedCount,
            dayCount = dayCount,
            todayMillis = todayMillis,
            yesterdayMillis = yesterdayMillis,
            currentStreakDays = computeOverallStreakDays(completed, today, zone),
            dailyTotals = dailyTotals,
            labelTotals = labelTotals
        )
    }

    /** 将每日打卡进度按「每 5 分钟一格」拆分为分格填充比例（最少 3 格、最多 12 格）。 */
    fun computeSegmentedProgress(
        todayMillis: Long,
        targetMillis: Long,
        minutesPerSegment: Int = 5,
        minSegments: Int = 3,
        maxSegments: Int = 12
    ): List<Float> {
        val safeMin = minSegments.coerceAtLeast(1)
        val safeMax = maxSegments.coerceAtLeast(safeMin)
        if (targetMillis <= 0L) return List(safeMin) { 0f }
        val stepMin = minutesPerSegment.coerceAtLeast(1)
        val targetMinutes = ((targetMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        val count = ((targetMinutes + stepMin - 1) / stepMin).coerceIn(safeMin, safeMax)
        val stepMillis = targetMillis.toDouble() / count.toDouble()
        val done = todayMillis.coerceAtLeast(0L).toDouble()
        return (0 until count).map { idx ->
            val start = idx * stepMillis
            ((done - start) / stepMillis).coerceIn(0.0, 1.0).toFloat()
        }
    }

    /** 若最近连续多条已完成记录均指向同一主题/事项（忽略「未分类」），返回交替切科提示。 */
    fun suggestSubjectSwitch(
        sessions: List<FocusTimerSessionEntity>,
        currentTitle: String?,
        streakThreshold: Int = 2
    ): String? {
        val target = currentTitle?.trim()?.takeIf { it.isNotEmpty() && it != "未分类" } ?: return null
        val threshold = streakThreshold.coerceAtLeast(2)
        val completed = sessions
            .filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED }
            .sortedByDescending { it.endedAt }
        if (completed.size < threshold) return null
        val recentSame = completed.take(threshold).all { it.displayTitle() == target }
        return if (recentSame) "已连续完成 $threshold 轮「$target」，建议适度切科或休息" else null
    }

    /** 提取最近使用过的自由标签（去重、按开始时间倒序）。 */
    fun topRecentLabels(sessions: List<FocusTimerSessionEntity>, limit: Int = 8): List<String> =
        sessions.sortedByDescending { it.startedAt }
            .mapNotNull { it.label?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .distinct()
            .take(limit)
}
