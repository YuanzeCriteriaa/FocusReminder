package com.example.focusreminder.focustimer.data

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.assignment.data.AssignmentRepository
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.focus.preset.FocusPresetManager
import com.example.focusreminder.focus.preset.TimetableFocusLink
import com.example.focusreminder.focustimer.notify.FocusTimerNotification
import com.example.focusreminder.focustimer.notify.FocusTimerScheduler
import com.example.focusreminder.todo.data.TodoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 专注计时应用级控制器（托管于 AppContainer.appScope）。
 * 串行化所有状态变更，负责：
 * - 起止时间戳落盘与杀进程/重启恢复；
 * - 专注链（主链 + 预约链 + 「下必为例」判例）与每日打卡自由计时双轨状态机；
 * - 无障碍前台停留自动监测（15 秒宽限 + 回溯扣除 + 单次/整轮暂停上限 + 自动恢复 + 每次切出提醒）；
 * - 监控预设联动（课表优先 + 自动暂停不撤预设 + 手动暂停/休息暂恢复 + 恢复前归属校验）；
 * - 持久化顺手打卡弹窗事件（勾选后防重复提示）；
 * - 监听 PageDisplayConfig.Page.FOCUS 静默状态，静默时立刻撤除通知但不停计时。
 */
class FocusTimerController(
    private val context: Context,
    private val appScope: CoroutineScope,
    private val store: FocusTimerStore,
    private val repository: FocusTimerRepository,
    private val presetManager: FocusPresetManager,
    private val todoRepository: TodoRepository,
    private val assignmentRepository: AssignmentRepository,
    private val calendarRepository: CalendarRepository
) {
    private val mutex = Mutex()

    private val _config = MutableStateFlow(store.loadConfig())
    val config: StateFlow<FocusTimerConfig> = _config.asStateFlow()

    private val _runtime = MutableStateFlow(store.loadRuntime())
    val runtime: StateFlow<FocusTimerRuntimeState> = _runtime.asStateFlow()

    private val _pendingCheckIn = MutableStateFlow(store.loadPendingCheckIn())
    val pendingCheckIn: StateFlow<PendingCheckInPrompt?> = _pendingCheckIn.asStateFlow()

    private val _pendingReflection = MutableStateFlow(store.loadPendingReflection())
    val pendingReflection: StateFlow<PendingReflectionPrompt?> = _pendingReflection.asStateFlow()

    private val _pendingScoutDone = MutableStateFlow(store.loadPendingScoutDone())
    val pendingScoutDone: StateFlow<PendingScoutDonePrompt?> = _pendingScoutDone.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _checkedInEvents = MutableSharedFlow<PendingCheckInPrompt>(extraBufferCapacity = 4)
    val checkedInEvents: SharedFlow<PendingCheckInPrompt> = _checkedInEvents.asSharedFlow()

    @Volatile
    private var cachedLauncherPackages: Set<String>? = null

    init {
        appScope.launch {
            runCatching { repository.ensureSeeded() }
            runCatching { PageDisplayConfig.load(context) }
            PageDisplayConfig.states.collect { cfg ->
                mutex.withLock {
                    val cur = _runtime.value
                    if (cfg.isDisturbancePaused(PageDisplayConfig.Page.FOCUS)) {
                        FocusTimerNotification.cancelAll(context)
                    } else if (cur.status != TimerStatus.IDLE && !cur.status.isPendingVerdict) {
                        FocusTimerNotification.postOngoing(context, cur, _config.value, System.currentTimeMillis())
                    }
                }
            }
        }
    }

    suspend fun updateConfig(transform: (FocusTimerConfig) -> FocusTimerConfig) = mutex.withLock {
        val next = transform(_config.value).effective()
        store.saveConfig(next)
        _config.value = next
        syncAlarmAndOngoing(_runtime.value, next, System.currentTimeMillis())
    }

    /** 启动/重启/恢复前台/闹钟触发时调用：结算已到期阶段并同步闹钟与常驻通知。 */
    suspend fun reconcile(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        reconcileLocked(nowMillis)
    }

    private suspend fun reconcileLocked(nowMillis: Long) {
        val cur = _runtime.value
        val cfg = _config.value

        // 1. 预约倒计时到期 → 严格纪律进裁决，否则直接退回空闲并提示
        if (cur.status == TimerStatus.RESERVING) {
            if (cur.reservationEndAtMillis > 0L && nowMillis >= cur.reservationEndAtMillis) {
                if (cur.strictDiscipline) {
                    val next = cur.copy(
                        status = TimerStatus.PENDING_AUX_VERDICT,
                        verdictTrigger = VerdictTrigger.RESERVATION_TIMEOUT,
                        verdictDetail = "预约超时，未在规定时间内开始专注"
                    )
                    FocusTimerNotification.postDone(
                        context,
                        "预约已超时",
                        "未按时开始专注，请打开时账裁决"
                    )
                    commitRuntime(next, nowMillis)
                } else {
                    FocusTimerNotification.postDone(
                        context,
                        "预约已结束",
                        "超时未开始专注，已自动取消预约"
                    )
                    commitRuntime(
                        FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds),
                        nowMillis
                    )
                }
            } else {
                syncAlarmAndOngoing(cur, cfg, nowMillis)
            }
            return
        }

        // 2. 运行中：先检查是否已超过 15 秒切出宽限（若仍在离开中则正式自动暂停）
        if (cur.status == TimerStatus.RUNNING && cur.phase == TimerPhase.FOCUS && cur.leaveStartedAtMillis > 0L) {
            if (isScreenOffOrLocked() || ComposeShellActivity.isForeground) {
                val cleared = cur.copy(leaveStartedAtMillis = 0L, leavePackageName = null)
                FocusTimerNotification.cancelLeaveAlert(context)
                commitRuntime(cleared, nowMillis)
            } else if (nowMillis - cur.leaveStartedAtMillis >= FocusTimerLogic.LEAVE_GRACE_MILLIS) {
                enterAutoPauseLocked(cur, cfg, nowMillis)
                return
            }
        }

        // 3. 运行中倒计时到期结算
        val latest = _runtime.value
        if (latest.status == TimerStatus.RUNNING) {
            val isChainFocus = latest.track == TimerTrack.CHAIN && latest.phase == TimerPhase.FOCUS && !latest.isScout
            val chainBefore = if (isChainFocus && latest.chainId != null) {
                repository.findChain(latest.chainId)
            } else null
            val nextChainIndex = chainBefore?.let { it.mainCount + 1 }

            val outcome = FocusTimerLogic.settleIfExpired(latest, cfg, nowMillis, nextChainIndex)
            if (outcome != null) {
                applyCompletionOutcomeLocked(latest, cfg, chainBefore, outcome, nowMillis)
                return
            }
            syncAlarmAndOngoing(latest, cfg, nowMillis)
            return
        }

        // 4. 专注链暂停超时检查（含 ColorOS 息屏竞态兜底）
        if (!latest.isScout && latest.status == TimerStatus.PAUSED && latest.track == TimerTrack.CHAIN && latest.phase == TimerPhase.FOCUS) {
            val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(latest, cfg)
            if (timeoutAt != null && nowMillis >= timeoutAt) {
                val suppressForLock = latest.pauseKind == PauseKind.AUTO &&
                    isScreenOffOrLocked() &&
                    (nowMillis - timeoutAt) < 10 * 60_000L
                if (!suppressForLock) {
                    val hitRound = FocusTimerLogic.isRoundPauseLimitExceeded(latest, cfg, nowMillis)
                    val detail = if (hitRound) {
                        "本轮累计暂停已超过 ${cfg.roundPauseLimitMinutes} 分钟"
                    } else {
                        "单次暂停已超过 ${cfg.singlePauseLimitMinutes} 分钟"
                    }
                    val next = latest.copy(
                        status = TimerStatus.PENDING_MAIN_VERDICT,
                        verdictTrigger = VerdictTrigger.PAUSE_TIMEOUT,
                        verdictDetail = detail
                    )
                    FocusTimerNotification.cancelLeaveAlert(context)
                    FocusTimerNotification.postDone(context, "专注暂停超时", "$detail，请打开时账裁决")
                    commitRuntime(next, nowMillis)
                    return
                }
            }
            syncAlarmAndOngoing(latest, cfg, nowMillis)
            return
        }

        syncAlarmAndOngoing(latest, cfg, nowMillis)
    }

    private suspend fun applyCompletionOutcomeLocked(
        cur: FocusTimerRuntimeState,
        cfg: FocusTimerConfig,
        chainBefore: FocusChainEntity?,
        outcome: FocusTimerLogic.CompletionOutcome,
        nowMillis: Long
    ) {
        FocusTimerNotification.cancelLeaveAlert(context)
        if (outcome.completedFocusSession != null) {
            val insertedId = repository.insertSession(outcome.completedFocusSession)
            if (!outcome.scoutCompleted && chainBefore != null && cur.track == TimerTrack.CHAIN) {
                val newMain = chainBefore.mainCount + 1
                repository.saveChain(
                    chainBefore.copy(
                        mainCount = newMain,
                        mainMax = maxOf(chainBefore.mainMax, newMain)
                    )
                )
            }
            if (outcome.scoutCompleted) {
                val scoutPrompt = PendingScoutDonePrompt(
                    track = cur.track,
                    durationMinutes = (outcome.completedFocusSession.actualDurationMillis / 60_000L).coerceAtLeast(1L).toInt(),
                    chainId = if (cur.track == TimerTrack.CHAIN) cur.chainId else null,
                    nodeId = if (cur.track == TimerTrack.CHAIN) cur.nodeId else null,
                    nodeTitle = if (cur.track == TimerTrack.CHAIN) cur.nodeTitle else null
                )
                store.savePendingScoutDone(scoutPrompt)
                _pendingScoutDone.value = scoutPrompt
            } else {
                queueReflectionPromptLocked(
                    sessionId = insertedId,
                    session = outcome.completedFocusSession,
                    checkInCandidate = outcome.checkInPrompt,
                    nodeTitle = cur.nodeTitle
                )
            }
        }

        var next = outcome.nextState
        when {
            outcome.scoutCompleted -> {
                restorePresetIfOwned(cur)
                next = next.copy(presetOwnedByTimer = false)
                FocusTimerNotification.postDone(context, "侦查完成", "可以开始正式专注，或再侦查一轮")
            }

            outcome.finishedPhase == TimerPhase.FOCUS && outcome.autoStartedNextPhase?.isBreak == true -> {
                restorePresetIfOwned(cur)
                next = next.copy(presetOwnedByTimer = false)
                val breakLabel = if (outcome.autoStartedNextPhase == TimerPhase.LONG_BREAK) "长休息" else "短休息"
                FocusTimerNotification.postDone(
                    context,
                    "专注完成 · 已开始$breakLabel",
                    "${cur.displayTitle()} 已计入专注记录"
                )
            }

            outcome.finishedPhase == TimerPhase.FOCUS -> {
                restorePresetIfOwned(cur)
                next = next.copy(presetOwnedByTimer = false)
                val body = when (next.pendingBreakPhase) {
                    TimerPhase.LONG_BREAK -> "本轮专注完成，可开始长休息"
                    TimerPhase.SHORT_BREAK -> "本轮专注完成，可开始短休息"
                    TimerPhase.FOCUS, null -> "${cur.displayTitle()} 已计入专注记录"
                }
                FocusTimerNotification.postDone(context, "专注完成", body)
            }

            outcome.finishedPhase?.isBreak == true && outcome.autoStartedNextPhase == TimerPhase.FOCUS -> {
                // 专注链自动连贯下一轮时使用该链自身的默认时长与模式
                if (next.track == TimerTrack.CHAIN && next.chainId != null) {
                    val chain = repository.findChain(next.chainId)
                    if (chain != null) {
                        val cMode = TimerMode.fromEntityMode(chain.defaultMode)
                        next = next.copy(
                            mode = cMode,
                            targetDurationMillis = if (cMode == TimerMode.POMODORO) chain.defaultDurationMinutes * 60_000L else 0L
                        )
                    }
                }
                val (owned, prevId) = applyPresetForFocus(
                    presetId = cur.sessionLinkedPresetId,
                    durationMillis = if (FocusTimerLogic.isCountdown(next)) next.targetDurationMillis else 0L
                )
                next = next.copy(
                    presetOwnedByTimer = owned,
                    previousPresetId = if (owned) prevId else cur.previousPresetId
                )
                FocusTimerNotification.postDone(
                    context,
                    "休息结束 · 已开始下一轮专注",
                    next.displayTitle()
                )
            }

            outcome.finishedPhase?.isBreak == true -> {
                restorePresetIfOwned(cur)
                next = next.copy(presetOwnedByTimer = false)
                FocusTimerNotification.postDone(context, "休息结束", "可随时开始下一轮专注")
            }
        }

        commitRuntime(next, nowMillis)
    }

    /** 开启专注链预约倒计时（预约期不切监控预设）。 */
    suspend fun startReservation(
        chain: FocusChainEntity,
        label: String?,
        linked: FocusLinkedItem?,
        nodeId: Long? = null,
        nodeTitle: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status.isPendingVerdict) return@withLock
        val cfg = _config.value.effective()
        FocusTimerScheduler.cancel(context)
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)

        val durMillis = cfg.reservationMinutes * 60_000L
        val next = FocusTimerRuntimeState(
            status = TimerStatus.RESERVING,
            track = TimerTrack.CHAIN,
            mode = TimerMode.fromEntityMode(chain.defaultMode),
            phase = TimerPhase.FOCUS,
            chainId = chain.id,
            chainName = chain.name,
            nodeId = nodeId,
            nodeTitle = nodeTitle?.trim()?.takeIf { it.isNotEmpty() },
            strictDiscipline = chain.strictDisciplineEnabled,
            checkinGoalIds = FocusTimerLogic.parseGoalIds(chain.checkinGoalIdsJson),
            reservationStartedAtMillis = nowMillis,
            reservationEndAtMillis = nowMillis + durMillis,
            completedFocusRounds = cur.completedFocusRounds,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            linkedType = linked?.type,
            linkedId = linked?.id,
            linkedTitle = linked?.title
        )
        commitRuntime(next, nowMillis)
    }

    /** 从通知栏或页内「立即开始」：完成预约（预约链 +1）并直接进入专注链计时。 */
    suspend fun startFromReservation(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status != TimerStatus.RESERVING) return@withLock
        if (nowMillis >= cur.reservationEndAtMillis && cur.reservationEndAtMillis > 0L) {
            reconcileLocked(nowMillis)
            return@withLock
        }
        val chain = cur.chainId?.let { repository.findChain(it) } ?: repository.loadActiveChain()
        if (chain == null) {
            _messages.tryEmit("暂无进行中的专注链，已取消预约")
            commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds), nowMillis)
            return@withLock
        }
        val newAux = chain.auxCount + 1
        val updatedChain = chain.copy(auxCount = newAux, auxMax = maxOf(chain.auxMax, newAux))
        repository.saveChain(updatedChain)
        startChainFocusLocked(
            chain = updatedChain,
            label = cur.label,
            linked = cur.toLinkedItem(),
            nodeId = cur.nodeId,
            nodeTitle = cur.nodeTitle,
            nowMillis = nowMillis
        )
    }

    /** 主动取消预约 → 严格纪律触发预约链裁决，否则直接取消。 */
    suspend fun cancelReservation(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status != TimerStatus.RESERVING) return@withLock
        if (cur.strictDiscipline) {
            val next = cur.copy(
                status = TimerStatus.PENDING_AUX_VERDICT,
                verdictTrigger = VerdictTrigger.RESERVATION_CANCEL,
                verdictDetail = "倒计时结束前主动取消预约"
            )
            commitRuntime(next, nowMillis)
        } else {
            _messages.tryEmit("已取消预约")
            commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds), nowMillis)
        }
    }

    /** 直接开始专注链计时。 */
    suspend fun startChainFocus(
        chain: FocusChainEntity,
        label: String?,
        linked: FocusLinkedItem?,
        nodeId: Long? = null,
        nodeTitle: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        if (_runtime.value.status.isPendingVerdict) return@withLock
        startChainFocusLocked(chain, label, linked, nodeId, nodeTitle, nowMillis)
    }

    private suspend fun startChainFocusLocked(
        chain: FocusChainEntity,
        label: String?,
        linked: FocusLinkedItem?,
        nodeId: Long? = null,
        nodeTitle: String? = null,
        nowMillis: Long
    ) {
        val cur = _runtime.value
        val cfg = _config.value.effective()
        FocusTimerScheduler.cancel(context)
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)

        val mode = TimerMode.fromEntityMode(chain.defaultMode)
        val targetMillis = if (mode == TimerMode.POMODORO) chain.defaultDurationMinutes * 60_000L else 0L
        val chosenPresetId = cfg.linkedPresetId
        val timetableActive = TimetableFocusLink.isSessionActive(context)
        val (owned, prevId) = applyPresetForFocus(chosenPresetId, targetMillis)
        if (!chosenPresetId.isNullOrBlank() && timetableActive) {
            _messages.tryEmit("课表监控中，未覆盖上课预设")
        }

        val next = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = TimerTrack.CHAIN,
            mode = mode,
            phase = TimerPhase.FOCUS,
            chainId = chain.id,
            chainName = chain.name,
            nodeId = nodeId,
            nodeTitle = nodeTitle?.trim()?.takeIf { it.isNotEmpty() },
            strictDiscipline = chain.strictDisciplineEnabled,
            checkinGoalIds = FocusTimerLogic.parseGoalIds(chain.checkinGoalIdsJson),
            startedAtMillis = nowMillis,
            accumulatedMillis = 0L,
            segmentStartedAtMillis = nowMillis,
            targetDurationMillis = targetMillis,
            completedFocusRounds = cur.completedFocusRounds,
            pendingBreakPhase = null,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            linkedType = linked?.type,
            linkedId = linked?.id,
            linkedTitle = linked?.title,
            presetOwnedByTimer = owned,
            previousPresetId = prevId,
            sessionLinkedPresetId = chosenPresetId
        )
        commitRuntime(next, nowMillis)
    }

    /** 开始每日打卡（自由计时）。 */
    suspend fun startFreeFocus(
        checkinGoalIds: List<Long>,
        label: String?,
        linked: FocusLinkedItem?,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status.isPendingVerdict) return@withLock
        val cfg = _config.value.effective()
        FocusTimerScheduler.cancel(context)
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)

        val mode = cfg.freeMode
        val targetMillis = if (mode == TimerMode.POMODORO) cfg.focusMinutes * 60_000L else 0L
        val chosenPresetId = cfg.linkedPresetId
        val timetableActive = TimetableFocusLink.isSessionActive(context)
        val (owned, prevId) = applyPresetForFocus(chosenPresetId, targetMillis)
        if (!chosenPresetId.isNullOrBlank() && timetableActive) {
            _messages.tryEmit("课表监控中，未覆盖上课预设")
        }

        val next = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = TimerTrack.FREE,
            mode = mode,
            phase = TimerPhase.FOCUS,
            chainId = null,
            chainName = null,
            checkinGoalIds = checkinGoalIds.distinct(),
            startedAtMillis = nowMillis,
            accumulatedMillis = 0L,
            segmentStartedAtMillis = nowMillis,
            targetDurationMillis = targetMillis,
            completedFocusRounds = cur.completedFocusRounds,
            pendingBreakPhase = null,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            linkedType = linked?.type,
            linkedId = linked?.id,
            linkedTitle = linked?.title,
            presetOwnedByTimer = owned,
            previousPresetId = prevId,
            sessionLinkedPresetId = chosenPresetId
        )
        commitRuntime(next, nowMillis)
    }

    /** 启动轻量侦查任务（默认 5 分钟）：不计主链 #N、不触发裁决、不切预设、不启用自动暂停。 */
    suspend fun startScout(
        track: TimerTrack,
        checkinGoalIds: List<Long>,
        label: String?,
        linked: FocusLinkedItem?,
        chainId: Long? = null,
        nodeId: Long? = null,
        nodeTitle: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status.isPendingVerdict) return@withLock
        val cfg = _config.value.effective()
        FocusTimerScheduler.cancel(context)
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)
        store.savePendingScoutDone(null)
        _pendingScoutDone.value = null

        val targetMillis = cfg.scoutMinutes * 60_000L
        val next = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = track,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            isScout = true,
            chainId = if (track == TimerTrack.CHAIN) chainId else null,
            chainName = null,
            nodeId = if (track == TimerTrack.CHAIN) nodeId else null,
            nodeTitle = if (track == TimerTrack.CHAIN) nodeTitle?.trim()?.takeIf { it.isNotEmpty() } else null,
            checkinGoalIds = if (track == TimerTrack.FREE) checkinGoalIds.distinct() else emptyList(),
            startedAtMillis = nowMillis,
            accumulatedMillis = 0L,
            segmentStartedAtMillis = nowMillis,
            targetDurationMillis = targetMillis,
            completedFocusRounds = cur.completedFocusRounds,
            pendingBreakPhase = null,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            linkedType = linked?.type,
            linkedId = linked?.id,
            linkedTitle = linked?.title
        )
        commitRuntime(next, nowMillis)
    }

    /** 手动暂停（应急兜底）：若持有监控预设则暂恢复开启前预设；专注链受单次/整轮缓冲限制。 */
    suspend fun pauseManual(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status != TimerStatus.RUNNING) return@withLock
        val elapsed = FocusTimerLogic.elapsedMillis(cur, nowMillis)
        val clamped = if (FocusTimerLogic.isCountdown(cur)) elapsed.coerceAtMost(cur.targetDurationMillis) else elapsed
        restorePresetIfOwned(cur)
        FocusTimerNotification.cancelLeaveAlert(context)
        val next = cur.copy(
            status = TimerStatus.PAUSED,
            accumulatedMillis = clamped,
            segmentStartedAtMillis = 0L,
            pausedAtMillis = nowMillis,
            pauseKind = PauseKind.MANUAL,
            pauseReasonPkg = null,
            leaveStartedAtMillis = 0L,
            leavePackageName = null,
            presetOwnedByTimer = false
        )
        commitRuntime(next, nowMillis)
    }

    suspend fun resume(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status != TimerStatus.PAUSED) return@withLock
        val cfg = _config.value
        // 若专注链已超时，先走裁决
        if (cur.track == TimerTrack.CHAIN && cur.phase == TimerPhase.FOCUS) {
            val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(cur, cfg)
            if (timeoutAt != null && nowMillis >= timeoutAt) {
                reconcileLocked(nowMillis)
                return@withLock
            }
        }
        resumeLocked(cur, nowMillis)
    }

    private suspend fun resumeLocked(cur: FocusTimerRuntimeState, nowMillis: Long) {
        val pauseDur = if (cur.pausedAtMillis > 0L && cur.phase == TimerPhase.FOCUS) {
            (nowMillis - cur.pausedAtMillis).coerceAtLeast(0L)
        } else 0L
        val remaining = if (FocusTimerLogic.isCountdown(cur)) {
            (cur.targetDurationMillis - cur.accumulatedMillis).coerceAtLeast(0L)
        } else 0L

        var owned = cur.presetOwnedByTimer
        var prevId = cur.previousPresetId
        if (cur.phase == TimerPhase.FOCUS && !cur.sessionLinkedPresetId.isNullOrBlank()) {
            if (!owned) {
                val (o, p) = applyPresetForFocus(cur.sessionLinkedPresetId, remaining)
                owned = o
                if (o) prevId = p
            } else if (remaining > 0L && pauseDur >= 5_000L && !TimetableFocusLink.isSessionActive(context)) {
                // 刷新 activeUntil 防止因暂停而提前过期（仅在当前仍为本计时器预设时）
                runCatching {
                    val state = presetManager.state.value
                    if (state.activePresetId == cur.sessionLinkedPresetId) {
                        presetManager.switchPreset(cur.sessionLinkedPresetId, remaining)
                    }
                }
            }
        }

        FocusTimerNotification.cancelLeaveAlert(context)
        val next = cur.copy(
            status = TimerStatus.RUNNING,
            segmentStartedAtMillis = nowMillis,
            pausedAtMillis = 0L,
            pauseKind = PauseKind.NONE,
            pauseReasonPkg = null,
            totalPausedMillisInRound = cur.totalPausedMillisInRound + pauseDur,
            leaveStartedAtMillis = 0L,
            leavePackageName = null,
            presetOwnedByTimer = owned,
            previousPresetId = prevId
        )
        commitRuntime(next, nowMillis)
    }

    /**
     * 无障碍服务与锁屏广播回调：自动监测前台停留（不碰 DetectionHelper）。
     * - 仅在 phase == FOCUS 且当前轨道启用了自动监测时生效；
     * - 休息期、预约期、待裁决态一律不干预；
     * - 离开满 15 秒自动暂停并回溯扣除 15 秒；每次切出时提醒；
     * - 自动暂停期间保持监控预设不撤；缓冲内切回允许范围或锁屏自动恢复。
     */
    suspend fun onForegroundObserved(
        packageName: String?,
        isScreenOffOrLocked: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        val cur = _runtime.value
        if (cur.isScout || cur.phase != TimerPhase.FOCUS) return@withLock
        if (cur.status != TimerStatus.RUNNING && cur.status != TimerStatus.PAUSED) return@withLock
        val cfg = _config.value.effective()
        if (!cfg.isAutoMonitorEnabledFor(cur.track)) return@withLock

        val blacklist = if (cfg.monitorMode == AppMonitorMode.BLACKLIST) {
            presetManager.state.value.activePreset?.rules
                ?.filter { it.enabled }
                ?.map { it.packageName }
                ?.toSet()
                .orEmpty()
        } else emptySet()

        val allowed = FocusTimerLogic.isForegroundAllowed(
            packageName = packageName,
            selfPackage = context.packageName,
            launcherPackages = getLauncherPackages(),
            isScreenOffOrLocked = isScreenOffOrLocked,
            monitorMode = cfg.monitorMode,
            whitelistPackages = cfg.whitelistPackages.toSet(),
            blacklistPackages = blacklist
        )

        if (cur.status == TimerStatus.RUNNING) {
            // 若倒计时已经自然到期，先结算
            val endAt = FocusTimerLogic.expectedEndAtMillis(cur)
            if (endAt != null && nowMillis >= endAt) {
                reconcileLocked(nowMillis)
                return@withLock
            }
            if (!allowed) {
                if (cur.leaveStartedAtMillis == 0L) {
                    val next = cur.copy(
                        leaveStartedAtMillis = nowMillis,
                        leavePackageName = packageName
                    )
                    val appName = resolveAppLabel(packageName)
                    val body = if (cur.track == TimerTrack.CHAIN && cur.strictDiscipline) {
                        val roundLeftMin = ((cfg.roundPauseLimitMinutes * 60_000L - cur.totalPausedMillisInRound)
                            .coerceAtLeast(0L) / 60_000L)
                        "正在使用「$appName」，15 秒后将自动暂停（单次限 ${cfg.singlePauseLimitMinutes} 分，本轮余 $roundLeftMin 分）"
                    } else {
                        "正在使用「$appName」，15 秒后将自动暂停"
                    }
                    FocusTimerNotification.postLeaveAlert(context, "已离开专注范围", body)
                    commitRuntime(next, nowMillis)
                } else if (nowMillis - cur.leaveStartedAtMillis >= FocusTimerLogic.LEAVE_GRACE_MILLIS) {
                    enterAutoPauseLocked(cur, cfg, nowMillis)
                }
            } else if (cur.leaveStartedAtMillis > 0L) {
                val cleared = cur.copy(leaveStartedAtMillis = 0L, leavePackageName = null)
                FocusTimerNotification.cancelLeaveAlert(context)
                commitRuntime(cleared, nowMillis)
            }
        } else if (cur.status == TimerStatus.PAUSED && cur.pauseKind == PauseKind.AUTO) {
            // 专注链先检查是否超时（锁屏瞬间若是实时收到 SCREEN_OFF 且尚未超时，直接恢复）
            if (cur.track == TimerTrack.CHAIN) {
                val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(cur, cfg)
                if (timeoutAt != null && nowMillis >= timeoutAt) {
                    reconcileLocked(nowMillis)
                    return@withLock
                }
            }
            if (allowed) {
                resumeLocked(cur, nowMillis)
            }
        }
    }

    private suspend fun enterAutoPauseLocked(
        cur: FocusTimerRuntimeState,
        cfg: FocusTimerConfig,
        nowMillis: Long
    ) {
        // 回溯扣除 15 秒宽限：以离开起始时刻作为暂停起算点
        val effectivePauseAt = cur.leaveStartedAtMillis.takeIf { it > 0L } ?: nowMillis
        val segDelta = if (cur.segmentStartedAtMillis > 0L) {
            (effectivePauseAt - cur.segmentStartedAtMillis).coerceAtLeast(0L)
        } else 0L
        val elapsed = cur.accumulatedMillis + segDelta
        val clamped = if (FocusTimerLogic.isCountdown(cur)) elapsed.coerceAtMost(cur.targetDurationMillis) else elapsed

        // 注意：自动暂停期间保持监控预设不撤！
        val paused = cur.copy(
            status = TimerStatus.PAUSED,
            accumulatedMillis = clamped,
            segmentStartedAtMillis = 0L,
            pausedAtMillis = effectivePauseAt,
            pauseKind = PauseKind.AUTO,
            pauseReasonPkg = cur.leavePackageName,
            leaveStartedAtMillis = 0L,
            leavePackageName = null
        )

        // 若已超过整轮或单次上限，直接进入裁决
        val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(paused, cfg)
        if (timeoutAt != null && nowMillis >= timeoutAt) {
            val hitRound = FocusTimerLogic.isRoundPauseLimitExceeded(paused, cfg, nowMillis)
            val detail = if (hitRound) {
                "本轮累计暂停已超过 ${cfg.roundPauseLimitMinutes} 分钟"
            } else {
                "单次暂停已超过 ${cfg.singlePauseLimitMinutes} 分钟"
            }
            val verdictState = paused.copy(
                status = TimerStatus.PENDING_MAIN_VERDICT,
                verdictTrigger = VerdictTrigger.PAUSE_TIMEOUT,
                verdictDetail = detail
            )
            FocusTimerNotification.cancelLeaveAlert(context)
            FocusTimerNotification.postDone(context, "专注暂停超时", "$detail，请打开时账裁决")
            commitRuntime(verdictState, nowMillis)
            return
        }

        val appName = resolveAppLabel(paused.pauseReasonPkg)
        val body = if (paused.track == TimerTrack.CHAIN && timeoutAt != null) {
            val leftMin = ((timeoutAt - nowMillis).coerceAtLeast(0L) + 59_999L) / 60_000L
            "停留「$appName」已自动暂停（已扣 15 秒）；约 $leftMin 分钟内返回允许应用或锁屏，超时将触发裁决"
        } else {
            "停留「$appName」已自动暂停，返回允许应用或锁屏自动继续"
        }
        FocusTimerNotification.postLeaveAlert(context, "专注已自动暂停", body)
        commitRuntime(paused, nowMillis)
    }

    /** 结束专注。 */
    suspend fun finishEarly(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status == TimerStatus.IDLE || cur.status.isPendingVerdict) return@withLock
        if (cur.status == TimerStatus.RESERVING) {
            if (cur.strictDiscipline) {
                val next = cur.copy(
                    status = TimerStatus.PENDING_AUX_VERDICT,
                    verdictTrigger = VerdictTrigger.RESERVATION_CANCEL,
                    verdictDetail = "倒计时结束前主动取消预约"
                )
                commitRuntime(next, nowMillis)
            } else {
                _messages.tryEmit("已取消预约")
                commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds), nowMillis)
            }
            return@withLock
        }
        if (cur.phase.isBreak) {
            skipBreakLocked(cur, nowMillis)
            return@withLock
        }

        // 若倒计时已经到期，走正常结算
        val endAt = FocusTimerLogic.expectedEndAtMillis(cur)
        if (cur.status == TimerStatus.RUNNING && endAt != null && nowMillis >= endAt) {
            reconcileLocked(nowMillis)
            return@withLock
        }

        val rawElapsed = FocusTimerLogic.elapsedMillis(cur, nowMillis)
        val elapsed = if (FocusTimerLogic.isCountdown(cur)) {
            rawElapsed.coerceAtMost(cur.targetDurationMillis)
        } else rawElapsed

        // 侦查任务提前结束：不触发裁决，满 1 分钟按普通记录保存（不计主链 #N）
        if (cur.isScout) {
            if (elapsed >= FocusTimerLogic.MIN_VALID_FOCUS_MILLIS) {
                val isChainScout = cur.track == TimerTrack.CHAIN
                repository.insertSession(
                    FocusTimerSessionEntity(
                        chainId = if (isChainScout) cur.chainId else null,
                        nodeId = if (isChainScout) cur.nodeId else null,
                        checkinGoalIdsJson = if (cur.track == TimerTrack.FREE) FocusTimerLogic.encodeGoalIds(cur.checkinGoalIds) else null,
                        trackType = FocusTimerSessionEntity.TRACK_FREE,
                        mode = FocusTimerSessionEntity.MODE_POMODORO,
                        status = FocusTimerSessionEntity.STATUS_COMPLETED,
                        label = cur.label?.trim()?.takeIf { it.isNotEmpty() }
                            ?: cur.nodeTitle?.trim()?.takeIf { it.isNotEmpty() }
                            ?: "侦查任务",
                        linkedType = cur.linkedType,
                        linkedId = cur.linkedId,
                        linkedTitle = cur.linkedTitle,
                        chainIndex = null,
                        chainBroken = false,
                        plannedDurationMillis = cur.targetDurationMillis,
                        actualDurationMillis = elapsed,
                        startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - elapsed,
                        endedAt = nowMillis,
                        createdAt = nowMillis
                    )
                )
                _messages.tryEmit("已保存侦查记录（${elapsed / 60_000L} 分钟）")
            } else {
                _messages.tryEmit("不足 1 分钟，未保存记录")
            }
            FocusTimerNotification.cancelLeaveAlert(context)
            restorePresetIfOwned(cur)
            commitRuntime(FocusTimerRuntimeState(track = cur.track, completedFocusRounds = cur.completedFocusRounds), nowMillis)
            return@withLock
        }

        // 专注链 + 倒计时 + 严格纪律：提前结束触发「下必为例」裁决
        if (cur.track == TimerTrack.CHAIN && cur.mode == TimerMode.POMODORO && cur.strictDiscipline) {
            val next = cur.copy(
                status = TimerStatus.PENDING_MAIN_VERDICT,
                accumulatedMillis = elapsed,
                segmentStartedAtMillis = 0L,
                verdictTrigger = VerdictTrigger.EARLY_FINISH,
                verdictDetail = "倒计时尚未结束（已专注 ${FocusTimerLogic.formatElapsedClock(elapsed)}）",
                leaveStartedAtMillis = 0L,
                leavePackageName = null
            )
            FocusTimerNotification.cancelLeaveAlert(context)
            commitRuntime(next, nowMillis)
            return@withLock
        }

        // 专注链 + 正计时/非严格倒计时：正常完成，满 1 分钟主链 +1
        // 自由计时（倒计时/正计时）：满 1 分钟记 COMPLETED，不足 1 分钟丢弃
        val status = FocusTimerLogic.classifyEarlyFinish(elapsed)
        if (status != null) {
            var chainIndex: Int? = null
            if (cur.track == TimerTrack.CHAIN && cur.chainId != null) {
                val chain = repository.findChain(cur.chainId)
                if (chain != null) {
                    val newMain = chain.mainCount + 1
                    chainIndex = newMain
                    repository.saveChain(chain.copy(mainCount = newMain, mainMax = maxOf(chain.mainMax, newMain)))
                }
            }
            val entity = FocusTimerSessionEntity(
                chainId = cur.chainId,
                nodeId = if (cur.track == TimerTrack.CHAIN) cur.nodeId else null,
                checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(cur.checkinGoalIds),
                trackType = cur.track.toEntityTrack(),
                mode = cur.mode.toEntityMode(),
                status = status,
                label = cur.label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: cur.nodeTitle?.trim()?.takeIf { it.isNotEmpty() },
                linkedType = cur.linkedType,
                linkedId = cur.linkedId,
                linkedTitle = cur.linkedTitle,
                chainIndex = chainIndex,
                chainBroken = false,
                plannedDurationMillis = cur.targetDurationMillis,
                actualDurationMillis = elapsed,
                startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - elapsed,
                endedAt = nowMillis,
                createdAt = nowMillis
            )
            val insertedId = repository.insertSession(entity)
            val checkInCandidate = if (cur.hasCheckInTarget()) {
                PendingCheckInPrompt(cur.linkedType!!, cur.linkedId!!, cur.linkedTitle!!)
            } else null
            if (cur.mode == TimerMode.STOPWATCH || (cur.track == TimerTrack.CHAIN && !cur.strictDiscipline)) {
                queueReflectionPromptLocked(insertedId, entity, checkInCandidate, cur.nodeTitle)
            } else if (checkInCandidate != null) {
                maybeSetCheckInPromptLocked(checkInCandidate)
            }
            val msg = if (chainIndex != null) {
                "已完成专注（${elapsed / 60_000L} 分钟）· 主链 #$chainIndex"
            } else {
                "已保存专注记录（${elapsed / 60_000L} 分钟）"
            }
            _messages.tryEmit(msg)
        } else {
            _messages.tryEmit("不足 1 分钟，未保存记录")
        }
        FocusTimerNotification.cancelLeaveAlert(context)
        restorePresetIfOwned(cur)
        commitRuntime(FocusTimerRuntimeState(track = cur.track, completedFocusRounds = 0), nowMillis)
    }

    /** 放弃本次专注（应急兜底）：专注链进「下必为例」裁决；自由计时直接记为已放弃。 */
    suspend fun abandon(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        if (cur.status == TimerStatus.IDLE || cur.status.isPendingVerdict) return@withLock
        if (cur.phase.isBreak) {
            skipBreakLocked(cur, nowMillis)
            return@withLock
        }
        val rawElapsed = FocusTimerLogic.elapsedMillis(cur, nowMillis)
        val elapsed = if (FocusTimerLogic.isCountdown(cur)) {
            rawElapsed.coerceAtMost(cur.targetDurationMillis)
        } else rawElapsed

        if (cur.isScout) {
            FocusTimerNotification.cancelLeaveAlert(context)
            restorePresetIfOwned(cur)
            _messages.tryEmit("已结束侦查任务")
            commitRuntime(FocusTimerRuntimeState(track = cur.track, completedFocusRounds = cur.completedFocusRounds), nowMillis)
            return@withLock
        }

        if (cur.track == TimerTrack.CHAIN && cur.strictDiscipline) {
            val next = cur.copy(
                status = TimerStatus.PENDING_MAIN_VERDICT,
                accumulatedMillis = elapsed,
                segmentStartedAtMillis = 0L,
                verdictTrigger = VerdictTrigger.ABANDON,
                verdictDetail = "主动放弃本次专注",
                leaveStartedAtMillis = 0L,
                leavePackageName = null
            )
            FocusTimerNotification.cancelLeaveAlert(context)
            commitRuntime(next, nowMillis)
            return@withLock
        }

        val safeElapsed = elapsed.coerceAtLeast(1_000L)
        repository.insertSession(
            FocusTimerSessionEntity(
                chainId = if (cur.track == TimerTrack.CHAIN) cur.chainId else null,
                nodeId = if (cur.track == TimerTrack.CHAIN) cur.nodeId else null,
                checkinGoalIdsJson = null,
                trackType = cur.track.toEntityTrack(),
                mode = cur.mode.toEntityMode(),
                status = FocusTimerSessionEntity.STATUS_ABANDONED,
                label = cur.label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: cur.nodeTitle?.trim()?.takeIf { it.isNotEmpty() },
                linkedType = cur.linkedType,
                linkedId = cur.linkedId,
                linkedTitle = cur.linkedTitle,
                chainBroken = false,
                plannedDurationMillis = cur.targetDurationMillis,
                actualDurationMillis = safeElapsed,
                startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - safeElapsed,
                endedAt = nowMillis,
                createdAt = nowMillis
            )
        )
        FocusTimerNotification.cancelLeaveAlert(context)
        restorePresetIfOwned(cur)
        _messages.tryEmit("已放弃本次专注（不计入统计）")
        commitRuntime(FocusTimerRuntimeState(track = cur.track, completedFocusRounds = 0), nowMillis)
    }

    /**
     * 处理「下必为例」裁决。
     * @param breakChain true = 判违规清零；false = 援引或新增判例并放行。
     */
    suspend fun resolveVerdict(
        breakChain: Boolean,
        existingPrecedentId: Long?,
        newReason: String?,
        nowMillis: Long = System.currentTimeMillis()
    ) = mutex.withLock {
        val cur = _runtime.value
        val cfg = _config.value.effective()
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)

        if (cur.status == TimerStatus.PENDING_AUX_VERDICT) {
            val chain = cur.chainId?.let { repository.findChain(it) } ?: repository.loadActiveChain()
            if (chain == null) {
                _messages.tryEmit("暂无进行中的专注链，已清除待裁决")
                commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds), nowMillis)
                return@withLock
            }
            if (breakChain) {
                repository.saveChain(chain.copy(auxCount = 0))
                _messages.tryEmit("已判违规，预约链清零（不影响主链）")
            } else {
                repository.recordPrecedent(
                    chainId = chain.id,
                    scope = FocusChainPrecedentEntity.SCOPE_AUX,
                    existingId = existingPrecedentId,
                    newReason = newReason
                )
                _messages.tryEmit("已按判例放行，预约链保留")
            }
            commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = cur.completedFocusRounds), nowMillis)
            return@withLock
        }

        if (cur.status != TimerStatus.PENDING_MAIN_VERDICT) return@withLock
        val chain = cur.chainId?.let { repository.findChain(it) } ?: repository.loadActiveChain()
        if (chain == null) {
            restorePresetIfOwned(cur)
            _messages.tryEmit("暂无进行中的专注链，已清除待裁决")
            commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = 0), nowMillis)
            return@withLock
        }
        val trigger = cur.verdictTrigger ?: VerdictTrigger.ABANDON
        val elapsed = cur.accumulatedMillis.coerceAtLeast(0L)
        val resolvedLabel = cur.label?.trim()?.takeIf { it.isNotEmpty() }
            ?: cur.nodeTitle?.trim()?.takeIf { it.isNotEmpty() }

        if (breakChain) {
            repository.saveChain(chain.copy(mainCount = 0))
            repository.insertSession(
                FocusTimerSessionEntity(
                    chainId = chain.id,
                    nodeId = cur.nodeId,
                    checkinGoalIdsJson = null,
                    trackType = FocusTimerSessionEntity.TRACK_CHAIN,
                    mode = cur.mode.toEntityMode(),
                    status = FocusTimerSessionEntity.STATUS_ABANDONED,
                    label = resolvedLabel,
                    linkedType = cur.linkedType,
                    linkedId = cur.linkedId,
                    linkedTitle = cur.linkedTitle,
                    chainBroken = true,
                    plannedDurationMillis = cur.targetDurationMillis,
                    actualDurationMillis = elapsed.coerceAtLeast(1_000L),
                    startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - elapsed.coerceAtLeast(1_000L),
                    endedAt = nowMillis,
                    createdAt = nowMillis
                )
            )
            restorePresetIfOwned(cur)
            _messages.tryEmit("已判违规，主链清零")
            commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = 0), nowMillis)
            return@withLock
        }

        // 下必为例：写入/援引判例并放行
        val reason = repository.recordPrecedent(
            chainId = chain.id,
            scope = FocusChainPrecedentEntity.SCOPE_MAIN,
            existingId = existingPrecedentId,
            newReason = newReason
        )
        when (trigger) {
            VerdictTrigger.PAUSE_TIMEOUT -> {
                // 保留主链并继续计时；若整轮余量已用尽，至少留出一次单次缓冲防立即再次超时
                val singleLimit = cfg.singlePauseLimitMinutes * 60_000L
                val roundLimit = cfg.roundPauseLimitMinutes * 60_000L
                val safeTotal = cur.totalPausedMillisInRound.coerceAtMost((roundLimit - singleLimit).coerceAtLeast(0L))
                val remaining = if (FocusTimerLogic.isCountdown(cur)) {
                    (cur.targetDurationMillis - cur.accumulatedMillis).coerceAtLeast(0L)
                } else 0L
                var owned = cur.presetOwnedByTimer
                var prevId = cur.previousPresetId
                if (!cur.sessionLinkedPresetId.isNullOrBlank()) {
                    if (!owned) {
                        val (o, p) = applyPresetForFocus(cur.sessionLinkedPresetId, remaining)
                        owned = o
                        if (o) prevId = p
                    } else if (remaining > 0L && !TimetableFocusLink.isSessionActive(context)) {
                        runCatching {
                            if (presetManager.state.value.activePresetId == cur.sessionLinkedPresetId) {
                                presetManager.switchPreset(cur.sessionLinkedPresetId, remaining)
                            }
                        }
                    }
                }
                val resumed = cur.copy(
                    status = TimerStatus.RUNNING,
                    segmentStartedAtMillis = nowMillis,
                    pausedAtMillis = 0L,
                    pauseKind = PauseKind.NONE,
                    pauseReasonPkg = null,
                    totalPausedMillisInRound = safeTotal,
                    verdictTrigger = null,
                    verdictDetail = null,
                    presetOwnedByTimer = owned,
                    previousPresetId = prevId
                )
                _messages.tryEmit("已按判例放行，继续本轮专注")
                commitRuntime(resumed, nowMillis)
            }

            VerdictTrigger.EARLY_FINISH -> {
                // 保留主链但不加 1；满 1 分钟记 COMPLETED 计入统计与已勾选每日打卡
                if (elapsed >= FocusTimerLogic.MIN_VALID_FOCUS_MILLIS) {
                    repository.insertSession(
                        FocusTimerSessionEntity(
                            chainId = chain.id,
                            nodeId = cur.nodeId,
                            checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(cur.checkinGoalIds),
                            trackType = FocusTimerSessionEntity.TRACK_CHAIN,
                            mode = cur.mode.toEntityMode(),
                            status = FocusTimerSessionEntity.STATUS_COMPLETED,
                            label = resolvedLabel,
                            linkedType = cur.linkedType,
                            linkedId = cur.linkedId,
                            linkedTitle = cur.linkedTitle,
                            chainIndex = null,
                            chainBroken = false,
                            precedentReason = reason,
                            plannedDurationMillis = cur.targetDurationMillis,
                            actualDurationMillis = elapsed,
                            startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - elapsed,
                            endedAt = nowMillis,
                            createdAt = nowMillis
                        )
                    )
                    if (cur.hasCheckInTarget()) {
                        maybeSetCheckInPromptLocked(
                            PendingCheckInPrompt(cur.linkedType!!, cur.linkedId!!, cur.linkedTitle!!)
                        )
                    }
                    _messages.tryEmit("已按判例放行，主链保留，时长已计入统计")
                } else {
                    _messages.tryEmit("已按判例放行，不足 1 分钟未保存")
                }
                restorePresetIfOwned(cur)
                commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = 0), nowMillis)
            }

            else -> {
                repository.insertSession(
                    FocusTimerSessionEntity(
                        chainId = chain.id,
                        nodeId = cur.nodeId,
                        checkinGoalIdsJson = null,
                        trackType = FocusTimerSessionEntity.TRACK_CHAIN,
                        mode = cur.mode.toEntityMode(),
                        status = FocusTimerSessionEntity.STATUS_ABANDONED,
                        label = resolvedLabel,
                        linkedType = cur.linkedType,
                        linkedId = cur.linkedId,
                        linkedTitle = cur.linkedTitle,
                        chainBroken = false,
                        precedentReason = reason,
                        plannedDurationMillis = cur.targetDurationMillis,
                        actualDurationMillis = elapsed.coerceAtLeast(1_000L),
                        startedAt = if (cur.startedAtMillis > 0L) cur.startedAtMillis else nowMillis - elapsed.coerceAtLeast(1_000L),
                        endedAt = nowMillis,
                        createdAt = nowMillis
                    )
                )
                restorePresetIfOwned(cur)
                _messages.tryEmit("已按判例放行，主链保留（不计入统计）")
                commitRuntime(FocusTimerRuntimeState(track = TimerTrack.CHAIN, completedFocusRounds = 0), nowMillis)
            }
        }
    }

    /** 从待休息状态开始休息（短休/长休）。 */
    suspend fun startBreak(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        val cur = _runtime.value
        val phase = cur.pendingBreakPhase ?: return@withLock
        val cfg = _config.value.effective()
        val duration = FocusTimerLogic.phaseDurationMillis(phase, cfg)
        FocusTimerNotification.cancelDone(context)
        val next = cur.copy(
            status = TimerStatus.RUNNING,
            phase = phase,
            startedAtMillis = nowMillis,
            accumulatedMillis = 0L,
            segmentStartedAtMillis = nowMillis,
            targetDurationMillis = duration,
            pendingBreakPhase = null,
            presetOwnedByTimer = false
        )
        commitRuntime(next, nowMillis)
    }

    /** 跳过当前或待开始的休息，回到空闲。 */
    suspend fun skipBreak(nowMillis: Long = System.currentTimeMillis()) = mutex.withLock {
        skipBreakLocked(_runtime.value, nowMillis)
    }

    private suspend fun skipBreakLocked(cur: FocusTimerRuntimeState, nowMillis: Long) {
        val wasLong = cur.phase == TimerPhase.LONG_BREAK || cur.pendingBreakPhase == TimerPhase.LONG_BREAK
        restorePresetIfOwned(cur)
        FocusTimerNotification.cancelDone(context)
        FocusTimerNotification.cancelLeaveAlert(context)
        val next = FocusTimerRuntimeState(
            track = cur.track,
            completedFocusRounds = if (wasLong) 0 else cur.completedFocusRounds
        )
        commitRuntime(next, nowMillis)
    }

    fun dismissCheckInPrompt() {
        store.savePendingCheckIn(null)
        _pendingCheckIn.value = null
    }

    suspend fun confirmCheckInPrompt() = mutex.withLock {
        val prompt = _pendingCheckIn.value ?: return@withLock
        store.savePendingCheckIn(null)
        _pendingCheckIn.value = null
        completeCheckInLocked(prompt)
    }

    fun dismissReflectionPrompt() {
        store.savePendingReflection(null)
        _pendingReflection.value = null
    }

    suspend fun submitReflectionPrompt(
        reflection: String?,
        completeCheckIn: Boolean,
        completeNode: Boolean = false
    ) = mutex.withLock {
        val prompt = _pendingReflection.value ?: return@withLock
        store.savePendingReflection(null)
        _pendingReflection.value = null
        val clean = reflection?.trim()?.takeIf { it.isNotEmpty() }
        var savedReflection = false
        if (clean != null && prompt.sessionId > 0L) {
            runCatching { repository.updateSessionReflection(prompt.sessionId, clean) }
                .onSuccess { savedReflection = true }
        }
        var nodeCompleted = false
        if (completeNode && prompt.chainId != null && prompt.nodeId != null) {
            nodeCompleted = completeNodeAndAdvanceLocked(prompt.chainId, prompt.nodeId)
        }
        val checkIn = prompt.checkInPrompt
        if (completeCheckIn && checkIn != null) {
            completeCheckInLocked(checkIn)
        } else if (!nodeCompleted && savedReflection) {
            _messages.tryEmit("已保存回想")
        }
    }

    fun dismissScoutDonePrompt() {
        store.savePendingScoutDone(null)
        _pendingScoutDone.value = null
    }

    private suspend fun queueReflectionPromptLocked(
        sessionId: Long,
        session: FocusTimerSessionEntity,
        checkInCandidate: PendingCheckInPrompt?,
        nodeTitle: String? = null
    ) {
        val openCheckIn = checkInCandidate?.let { resolveOpenCheckInLocked(it) }
        val recent = runCatching { repository.loadRecentCompleted(5) }.getOrDefault(emptyList())
        val switchHint = FocusTimerLogic.suggestSubjectSwitch(recent, session.displayTitle())

        var promptChainId: Long? = null
        var promptNodeId: Long? = null
        var promptNodeTitle: String? = null
        var suggestCompleteNode = false
        val cid = session.chainId
        val nid = session.nodeId
        if (cid != null && nid != null) {
            runCatching {
                val nodes = repository.loadNodesByChain(cid)
                val snap = FocusChainTreeLogic.buildTreeSnapshot(nodes, emptyList(), cid)
                val summary = snap.nodesById[nid]
                if (summary != null && summary.isLeaf && !summary.isCompleted) {
                    promptChainId = cid
                    promptNodeId = nid
                    promptNodeTitle = nodeTitle?.trim()?.takeIf { it.isNotEmpty() } ?: summary.title
                    suggestCompleteNode = summary.allChecklistDone
                }
            }
        }

        val prompt = PendingReflectionPrompt(
            sessionId = sessionId,
            title = session.displayTitle(),
            durationMinutes = (session.actualDurationMillis / 60_000L).coerceAtLeast(1L),
            switchSubjectHint = switchHint,
            checkInPrompt = openCheckIn,
            chainId = promptChainId,
            nodeId = promptNodeId,
            nodeTitle = promptNodeTitle,
            suggestCompleteNode = suggestCompleteNode
        )
        store.savePendingReflection(prompt)
        _pendingReflection.value = prompt
    }

    private suspend fun completeNodeAndAdvanceLocked(chainId: Long, nodeId: Long): Boolean {
        return runCatching {
            val nodes = repository.loadNodesByChain(chainId)
            val before = FocusChainTreeLogic.buildTreeSnapshot(nodes, emptyList(), chainId)
            val target = before.nodesById[nodeId] ?: return@runCatching false
            if (!target.isLeaf || target.isCompleted) return@runCatching false
            val now = System.currentTimeMillis()
            val updatedEntity = target.entity.copy(completedAt = now, updatedAt = now)
            repository.upsertNode(updatedEntity)
            val updatedNodes = nodes.map { if (it.id == nodeId) updatedEntity else it }
            val after = FocusChainTreeLogic.buildTreeSnapshot(updatedNodes, emptyList(), chainId)
            val nextLeafId = FocusChainTreeLogic.nextIncompleteLeaf(after, nodeId)
            val nextSelected = nextLeafId ?: after.rootId
            repository.updateSelectedNode(chainId, nextSelected)
            if (nextLeafId != null) {
                val nextTitle = after.nodesById[nextLeafId]?.title.orEmpty()
                _messages.tryEmit("已完成本节，切至「$nextTitle」")
            } else {
                _messages.tryEmit("已完成本节，全部节点已完成")
            }
            true
        }.getOrDefault(false)
    }

    private suspend fun completeCheckInLocked(prompt: PendingCheckInPrompt) {
        runCatching {
            when (prompt.linkedType) {
                FocusTimerSessionEntity.LINK_TASK -> calendarRepository.setTaskCompleted(prompt.linkedId, true)
                FocusTimerSessionEntity.LINK_TODO -> todoRepository.complete(prompt.linkedId)
                FocusTimerSessionEntity.LINK_ASSIGNMENT -> assignmentRepository.complete(prompt.linkedId)
            }
        }.onSuccess {
            // 清理 runtime 中相同绑定引用，避免自动衔接后重复弹出
            val cur = _runtime.value
            if (cur.linkedType == prompt.linkedType && cur.linkedId == prompt.linkedId) {
                val cleared = cur.copy(linkedType = null, linkedId = null, linkedTitle = null)
                store.saveRuntime(cleared)
                _runtime.value = cleared
            }
            _checkedInEvents.tryEmit(prompt)
            _messages.tryEmit("已勾选完成：${prompt.linkedTitle}")
        }.onFailure {
            _messages.tryEmit("勾选完成失败：${it.message ?: "请去日历页操作"}")
        }
    }

    private suspend fun resolveOpenCheckInLocked(prompt: PendingCheckInPrompt): PendingCheckInPrompt? {
        val stillOpen = runCatching {
            when (prompt.linkedType) {
                FocusTimerSessionEntity.LINK_TASK ->
                    calendarRepository.loadTask(prompt.linkedId)?.let { it.enabled && it.completedAt == null } == true
                FocusTimerSessionEntity.LINK_TODO -> todoRepository.find(prompt.linkedId)?.completedAt == null
                FocusTimerSessionEntity.LINK_ASSIGNMENT -> assignmentRepository.find(prompt.linkedId)?.completedAt == null
                else -> false
            }
        }.getOrDefault(false)
        return if (stillOpen) prompt else null
    }

    private suspend fun maybeSetCheckInPromptLocked(prompt: PendingCheckInPrompt) {
        val open = resolveOpenCheckInLocked(prompt) ?: return
        store.savePendingCheckIn(open)
        _pendingCheckIn.value = open
    }

    suspend fun addManualSession(
        startedAtMillis: Long,
        durationMillis: Long,
        checkinGoalIds: List<Long>,
        label: String?,
        linked: FocusLinkedItem?
    ) {
        val safeDuration = durationMillis.coerceAtLeast(FocusTimerLogic.MIN_VALID_FOCUS_MILLIS)
        val now = System.currentTimeMillis()
        repository.insertSession(
            FocusTimerSessionEntity(
                chainId = null,
                checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(checkinGoalIds),
                trackType = FocusTimerSessionEntity.TRACK_MANUAL,
                mode = FocusTimerSessionEntity.MODE_MANUAL,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = label?.trim()?.takeIf { it.isNotEmpty() },
                linkedType = linked?.type,
                linkedId = linked?.id,
                linkedTitle = linked?.title,
                plannedDurationMillis = 0L,
                actualDurationMillis = safeDuration,
                startedAt = startedAtMillis,
                endedAt = startedAtMillis + safeDuration,
                createdAt = now
            )
        )
        _messages.tryEmit("已补录专注记录")
    }

    suspend fun deleteSession(id: Long) {
        repository.deleteSession(id)
        _messages.tryEmit("已删除记录")
    }

    suspend fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    private fun commitRuntime(next: FocusTimerRuntimeState, nowMillis: Long) {
        val clean = next.sanitized()
        store.saveRuntime(clean)
        _runtime.value = clean
        syncAlarmAndOngoing(clean, _config.value, nowMillis)
    }

    private fun syncAlarmAndOngoing(
        state: FocusTimerRuntimeState,
        config: FocusTimerConfig,
        nowMillis: Long
    ) {
        val nextAlarm = FocusTimerLogic.nextAlarmAtMillis(state, config)
        if (nextAlarm != null) {
            FocusTimerScheduler.schedule(context, nextAlarm.coerceAtLeast(nowMillis + 500L))
        } else {
            FocusTimerScheduler.cancel(context)
        }
        if (state.status == TimerStatus.IDLE || state.status.isPendingVerdict) {
            FocusTimerNotification.cancelOngoing(context)
        } else {
            FocusTimerNotification.postOngoing(context, state, config, nowMillis)
        }
    }

    /** 课表优先：仅非课时窗且目标预设存在时接管，返回 (owned, previousPresetId)。 */
    private suspend fun applyPresetForFocus(
        presetId: String?,
        durationMillis: Long
    ): Pair<Boolean, String?> {
        if (presetId.isNullOrBlank()) return false to null
        if (TimetableFocusLink.isSessionActive(context)) return false to null
        return runCatching {
            presetManager.ensureInitialized()
            val state = presetManager.state.value
            val prevId = state.activePresetId
            if (state.presets.none { it.id == presetId }) return@runCatching false to null
            if (prevId == presetId) return@runCatching false to null
            val switched = presetManager.switchPreset(presetId, durationMillis)
            switched to (if (switched) prevId else null)
        }.getOrDefault(false to null)
    }

    /** 休息/手动暂停/结束/放弃时恢复开启前预设；若当前已进入课表监控或已被用户切走则不覆盖。 */
    private suspend fun restorePresetIfOwned(state: FocusTimerRuntimeState) {
        if (!state.presetOwnedByTimer) return
        if (TimetableFocusLink.isSessionActive(context)) return
        runCatching {
            presetManager.ensureInitialized()
            val current = presetManager.state.value
            if (!state.sessionLinkedPresetId.isNullOrBlank() &&
                current.activePresetId != state.sessionLinkedPresetId
            ) {
                return@runCatching
            }
            val targetId = state.previousPresetId?.takeIf { id ->
                current.presets.any { it.id == id }
            } ?: current.defaultPresetId
            if (targetId.isNotBlank() && targetId != current.activePresetId) {
                presetManager.switchPreset(targetId, 0L)
            }
        }
    }

    private fun isScreenOffOrLocked(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return !interactive || locked
    }

    private fun getLauncherPackages(): Set<String> {
        cachedLauncherPackages?.let { return it }
        val resolved = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())
        cachedLauncherPackages = resolved
        return resolved
    }

    private fun resolveAppLabel(packageName: String?): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "其他应用"
        _config.value.whitelistLabels[pkg]?.let { return it }
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }
}
