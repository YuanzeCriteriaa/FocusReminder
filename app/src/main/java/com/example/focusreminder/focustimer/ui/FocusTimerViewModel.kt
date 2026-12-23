package com.example.focusreminder.focustimer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.focus.preset.TimetableFocusLink
import com.example.focusreminder.focustimer.data.AppMonitorMode
import com.example.focusreminder.focustimer.data.CheckinGoalProgress
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.data.FocusTimerConfig
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.FocusTimerRuntimeState
import com.example.focusreminder.focustimer.data.PendingCheckInPrompt
import com.example.focusreminder.focustimer.data.PendingReflectionPrompt
import com.example.focusreminder.focustimer.data.PendingScoutDonePrompt
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerStatus
import com.example.focusreminder.focustimer.data.TimerTrack
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FocusLinkableOptions(
    val events: List<FocusLinkedItem> = emptyList(),
    val todos: List<FocusLinkedItem> = emptyList(),
    val assignments: List<FocusLinkedItem> = emptyList()
)

data class FocusTimerUiState(
    val config: FocusTimerConfig = FocusTimerConfig(),
    val runtime: FocusTimerRuntimeState = FocusTimerRuntimeState(),
    val activeChain: FocusChainEntity? = null,
    val precedents: List<FocusChainPrecedentEntity> = emptyList(),
    val checkinGoals: List<FocusCheckinGoalEntity> = emptyList(),
    val checkinProgress: List<CheckinGoalProgress> = emptyList(),
    val presets: List<FocusPreset> = emptyList(),
    val activeBlacklistCount: Int = 0,
    val timetableSessionActive: Boolean = false,
    val accessibilityRunning: Boolean = false,
    val draftLabel: String = "",
    val draftLinked: FocusLinkedItem? = null,
    val todaySessions: List<FocusTimerSessionEntity> = emptyList(),
    val allSessions: List<FocusTimerSessionEntity> = emptyList(),
    val recentLabels: List<String> = emptyList(),
    val todayCompletedMillis: Long = 0L,
    val todayCompletedCount: Int = 0,
    val linkable: FocusLinkableOptions = FocusLinkableOptions(),
    val pendingCheckIn: PendingCheckInPrompt? = null,
    val pendingReflection: PendingReflectionPrompt? = null,
    val pendingScoutDone: PendingScoutDonePrompt? = null
) {
    /** 当前应展示的视图：有进行中/待休息/待裁决的计时或预约时自动切到对应视图，否则记住上次停留。 */
    val effectiveTrack: TimerTrack
        get() = if (runtime.status.isActiveOrPending || runtime.pendingBreakPhase != null) {
            runtime.track
        } else {
            config.lastTrack
        }

    val selectedGoalProgress: CheckinGoalProgress?
        get() {
            if (checkinProgress.isEmpty()) return null
            val targetId = config.selectedCheckinGoalId
            return checkinProgress.firstOrNull { it.goal.id == targetId } ?: checkinProgress.first()
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class FocusTimerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FocusBookApplication
    private val container = app.container
    private val controller = container.focusTimerController
    private val repository = container.focusTimerRepository

    private val _ui = MutableStateFlow(FocusTimerUiState())
    val ui: StateFlow<FocusTimerUiState> = _ui.asStateFlow()

    val messages: SharedFlow<String> = controller.messages

    init {
        val chainsFlow = repository.observeChains()
        val precedentsFlow = chainsFlow
            .map { it.firstOrNull()?.id }
            .distinctUntilChanged()
            .flatMapLatest { id ->
                if (id == null) flowOf(emptyList()) else repository.observePrecedents(id)
            }

        val promptsFlow = combine(
            controller.pendingCheckIn,
            controller.pendingReflection,
            controller.pendingScoutDone
        ) { checkIn, reflection, scoutDone ->
            Triple(checkIn, reflection, scoutDone)
        }

        val coreFlow = combine(
            controller.config,
            controller.runtime,
            container.focusPresetManager.state,
            promptsFlow
        ) { config, runtime, presetState, prompts ->
            Quad(config, runtime, presetState, prompts)
        }

        val dataFlow = combine(
            repository.observeAllSessions(),
            chainsFlow,
            repository.observeCheckinGoals(),
            precedentsFlow
        ) { sessions, chains, goals, precedents ->
            Quad(sessions, chains, goals, precedents)
        }

        viewModelScope.launch {
            combine(coreFlow, dataFlow) { core, data ->
                val (config, runtime, presetState, prompts) = core
                val (checkIn, reflection, scoutDone) = prompts
                val (sessions, chains, goals, precedents) = data
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val todayList = sessions.filter { s ->
                    Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate() == today
                }
                val completedToday = todayList.filter {
                    it.status == FocusTimerSessionEntity.STATUS_COMPLETED
                }
                val activeBlacklistCount = presetState.activePreset?.rules?.count { it.enabled } ?: 0
                _ui.value.copy(
                    config = config,
                    runtime = runtime,
                    activeChain = chains.firstOrNull(),
                    precedents = precedents,
                    checkinGoals = goals,
                    checkinProgress = FocusTimerLogic.computeCheckinProgress(goals, sessions, today, zone),
                    presets = presetState.presets,
                    activeBlacklistCount = activeBlacklistCount,
                    timetableSessionActive = TimetableFocusLink.isSessionActive(app),
                    accessibilityRunning = MonitorAccessibilityService.isActuallyRunning(app),
                    todaySessions = todayList,
                    allSessions = sessions,
                    recentLabels = FocusTimerLogic.topRecentLabels(sessions),
                    todayCompletedMillis = completedToday.sumOf { it.actualDurationMillis },
                    todayCompletedCount = completedToday.size,
                    pendingCheckIn = checkIn,
                    pendingReflection = reflection,
                    pendingScoutDone = scoutDone
                )
            }.collect { next ->
                _ui.value = next
            }
        }

        viewModelScope.launch {
            controller.checkedInEvents.collect { prompt ->
                _ui.update { cur ->
                    if (cur.draftLinked?.type == prompt.linkedType && cur.draftLinked.id == prompt.linkedId) {
                        cur.copy(draftLinked = null)
                    } else cur
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.ensureSeeded() }
            runCatching { container.focusPresetManager.ensureInitialized() }
            controller.reconcile()
        }
    }

    fun onResume() {
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    timetableSessionActive = TimetableFocusLink.isSessionActive(app),
                    accessibilityRunning = MonitorAccessibilityService.isActuallyRunning(app)
                )
            }
            controller.reconcile()
        }
    }

    fun setTrack(track: TimerTrack) {
        viewModelScope.launch { controller.updateConfig { it.copy(lastTrack = track) } }
    }

    fun setSelectedCheckinGoal(goalId: Long?, noCheckin: Boolean) {
        viewModelScope.launch {
            controller.updateConfig { it.copy(selectedCheckinGoalId = goalId, freeNoCheckin = noCheckin) }
        }
    }

    fun setFreeMode(mode: TimerMode) {
        viewModelScope.launch { controller.updateConfig { it.copy(freeMode = mode) } }
    }

    fun setFocusMinutes(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(focusMinutes = minutes) } }
    }

    fun setShortBreakMinutes(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(shortBreakMinutes = minutes) } }
    }

    fun setLongBreakMinutes(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(longBreakMinutes = minutes) } }
    }

    fun setRoundsBeforeLongBreak(rounds: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(roundsBeforeLongBreak = rounds) } }
    }

    fun setBreakEnabled(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(breakEnabled = enabled) } }
    }

    fun setAutoContinue(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(autoContinue = enabled) } }
    }

    fun setScoutMinutes(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(scoutMinutes = minutes) } }
    }

    fun setChainReadyConfirm(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(chainReadyConfirmEnabled = enabled) } }
    }

    fun setFreeReadyConfirm(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(freeReadyConfirmEnabled = enabled) } }
    }

    fun setReservationMinutes(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(reservationMinutes = minutes) } }
    }

    fun setSinglePauseLimit(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(singlePauseLimitMinutes = minutes) } }
    }

    fun setRoundPauseLimit(minutes: Int) {
        viewModelScope.launch { controller.updateConfig { it.copy(roundPauseLimitMinutes = minutes) } }
    }

    fun setLinkedPreset(presetId: String?) {
        viewModelScope.launch { controller.updateConfig { it.copy(linkedPresetId = presetId) } }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(keepScreenOn = enabled) } }
    }

    fun setChainAutoMonitor(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(chainAutoMonitorEnabled = enabled) } }
    }

    fun setFreeAutoMonitor(enabled: Boolean) {
        viewModelScope.launch { controller.updateConfig { it.copy(freeAutoMonitorEnabled = enabled) } }
    }

    fun setMonitorMode(mode: AppMonitorMode) {
        viewModelScope.launch { controller.updateConfig { it.copy(monitorMode = mode) } }
    }

    fun setWhitelist(packages: List<String>, labels: Map<String, String>) {
        viewModelScope.launch {
            controller.updateConfig {
                it.copy(
                    whitelistPackages = packages,
                    whitelistLabels = labels
                )
            }
        }
    }

    fun markEmptyWhitelistPrompted() {
        viewModelScope.launch { controller.updateConfig { it.copy(emptyWhitelistPrompted = true) } }
    }

    fun setDraftSelection(label: String, linked: FocusLinkedItem?) {
        _ui.update { it.copy(draftLabel = label.trim(), draftLinked = linked) }
    }

    /**
     * 消费来自 AI 助手的预填草稿请求（v2.17.0 方案 B）：
     * 仅预填视图/自由计时参数/草稿标签与绑定事项，不自动开表、不覆写专注链默认配置。
     */
    fun applyPrefill(request: FocusTimerPrefillRequest) {
        val current = _ui.value
        val runtime = current.runtime
        if (runtime.status.isActiveOrPending || runtime.pendingBreakPhase != null) {
            viewModelScope.launch {
                controller.emitMessage(
                    when {
                        runtime.status.isPendingVerdict -> "有待裁决记录，请先处理"
                        runtime.status == TimerStatus.RESERVING -> "预约中，暂不覆盖草稿"
                        runtime.status == TimerStatus.RUNNING || runtime.status == TimerStatus.PAUSED ->
                            "计时中，暂不覆盖草稿"
                        else -> "待休息，请先开始或跳过休息"
                    }
                )
            }
            return
        }

        val targetTrack = when {
            request.intent == FocusPrepareIntent.RESERVE -> TimerTrack.CHAIN
            request.track != null -> request.track
            else -> current.effectiveTrack
        }
        viewModelScope.launch {
            controller.updateConfig { cfg ->
                var next = cfg.copy(lastTrack = targetTrack)
                if (targetTrack == TimerTrack.FREE) {
                    if (request.freeNoCheckin != null) {
                        next = next.copy(freeNoCheckin = request.freeNoCheckin)
                    }
                    if (request.checkinGoalId != null && current.checkinGoals.any { it.id == request.checkinGoalId }) {
                        next = next.copy(selectedCheckinGoalId = request.checkinGoalId, freeNoCheckin = false)
                    }
                    if (request.freeMode != null) {
                        next = next.copy(freeMode = request.freeMode)
                    }
                    val effectiveMode = request.freeMode ?: next.freeMode
                    if (effectiveMode == TimerMode.POMODORO && request.focusMinutes != null) {
                        next = next.copy(focusMinutes = request.focusMinutes.coerceIn(1, 240))
                    }
                }
                next
            }
            if (request.label != null || request.linkedItem != null) {
                _ui.update { cur ->
                    cur.copy(
                        draftLabel = request.label?.trim().orEmpty(),
                        draftLinked = request.linkedItem
                    )
                }
            }
            val cfg = current.config.effective()
            when (request.intent) {
                FocusPrepareIntent.SCOUT ->
                    controller.emitMessage("已填好侦查草稿，点击「${cfg.scoutMinutes} 分钟侦查」开始")
                FocusPrepareIntent.RESERVE ->
                    controller.emitMessage("已填好预约草稿，点击「预约 ${cfg.reservationMinutes} 分钟后」开始")
                FocusPrepareIntent.START_FOCUS ->
                    controller.emitMessage("已填好专注草稿，确认后点击开始")
            }
        }
    }

    fun refreshLinkableOptions() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val zone = ZoneId.systemDefault()
                val todayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
                val horizonEnd = todayStart + 14L * 24L * 60L * 60L * 1000L
                val timeFmt = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.getDefault())

                val events = runCatching { container.calendarRepository.allEvents() }
                    .getOrDefault(emptyList())
                    .filter { it.enabled && it.endAt >= todayStart && it.startAt <= horizonEnd }
                    .sortedBy { it.startAt }
                    .take(30)
                    .map { e ->
                        FocusLinkedItem(
                            type = FocusTimerSessionEntity.LINK_EVENT,
                            id = e.id,
                            title = e.title,
                            subtitle = if (e.allDay) "全天" else {
                                Instant.ofEpochMilli(e.startAt).atZone(zone).format(timeFmt)
                            }
                        )
                    }

                val todos = runCatching { container.todoRepository.loadAll() }
                    .getOrDefault(emptyList())
                    .filter { it.enabled && it.completedAt == null }
                    .sortedBy { it.startAt }
                    .take(30)
                    .map { t ->
                        FocusLinkedItem(
                            type = FocusTimerSessionEntity.LINK_TODO,
                            id = t.id,
                            title = t.title,
                            subtitle = Instant.ofEpochMilli(t.startAt).atZone(zone).format(timeFmt)
                        )
                    }

                val assignments = runCatching { container.assignmentRepository.loadUnfinished() }
                    .getOrDefault(emptyList())
                    .sortedBy { it.dueAt }
                    .take(30)
                    .map { a ->
                        val due = Instant.ofEpochMilli(a.dueAt).atZone(zone).format(timeFmt)
                        FocusLinkedItem(
                            type = FocusTimerSessionEntity.LINK_ASSIGNMENT,
                            id = a.id,
                            title = a.title,
                            subtitle = listOfNotNull(
                                a.course?.substringBefore('|')?.trim()?.takeIf { it.isNotEmpty() },
                                "截止 $due"
                            ).joinToString(" · ")
                        )
                    }

                FocusLinkableOptions(events = events, todos = todos, assignments = assignments)
            }
            _ui.update { it.copy(linkable = loaded) }
        }
    }

    fun startChainFocus() {
        val current = _ui.value
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        viewModelScope.launch {
            val chain = current.activeChain ?: repository.ensureDefaultChain()
            controller.startChainFocus(chain, label, linked)
        }
    }

    fun startReservation() {
        val current = _ui.value
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        viewModelScope.launch {
            val chain = current.activeChain ?: repository.ensureDefaultChain()
            controller.startReservation(chain, label, linked)
        }
    }

    fun startFromReservation() = viewModelScope.launch { controller.startFromReservation() }

    fun cancelReservation() = viewModelScope.launch { controller.cancelReservation() }

    fun startScout() {
        val current = _ui.value
        val track = current.effectiveTrack
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        val goalIds = if (track == TimerTrack.FREE && !current.config.freeNoCheckin) {
            listOfNotNull(current.selectedGoalProgress?.goal?.id)
        } else {
            emptyList()
        }
        viewModelScope.launch { controller.startScout(track, goalIds, label, linked) }
    }

    fun startFreeFocus() {
        val current = _ui.value
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        val goalIds = if (current.config.freeNoCheckin) {
            emptyList()
        } else {
            listOfNotNull(current.selectedGoalProgress?.goal?.id)
        }
        viewModelScope.launch { controller.startFreeFocus(goalIds, label, linked) }
    }

    fun pauseManual() = viewModelScope.launch { controller.pauseManual() }

    fun resume() = viewModelScope.launch { controller.resume() }

    fun finishEarly() = viewModelScope.launch { controller.finishEarly() }

    fun abandon() = viewModelScope.launch { controller.abandon() }

    fun startBreak() = viewModelScope.launch { controller.startBreak() }

    fun skipBreak() = viewModelScope.launch { controller.skipBreak() }

    fun tickReconcile() = viewModelScope.launch { controller.reconcile() }

    fun resolveVerdict(breakChain: Boolean, existingPrecedentId: Long?, newReason: String?) {
        viewModelScope.launch {
            controller.resolveVerdict(breakChain, existingPrecedentId, newReason)
        }
    }

    fun saveChainSettings(
        name: String,
        cue: String,
        defaultMode: TimerMode,
        defaultDurationMinutes: Int,
        checkinGoalIds: List<Long>
    ) {
        viewModelScope.launch {
            val base = _ui.value.activeChain ?: repository.ensureDefaultChain()
            repository.saveChain(
                base.copy(
                    name = name.trim().ifBlank { "主专注链" },
                    cue = cue.trim().takeIf { it.isNotEmpty() },
                    defaultMode = defaultMode.toEntityMode(),
                    defaultDurationMinutes = defaultDurationMinutes.coerceIn(1, 240),
                    checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(checkinGoalIds)
                )
            )
            controller.emitMessage("已更新专注链设置")
        }
    }

    fun updatePrecedent(id: Long, reason: String) {
        viewModelScope.launch {
            repository.updatePrecedentReason(id, reason)
            controller.emitMessage("已更新判例")
        }
    }

    fun deletePrecedent(id: Long) {
        viewModelScope.launch {
            repository.deletePrecedent(id)
            controller.emitMessage("已删除判例")
        }
    }

    fun saveCheckinGoal(existing: FocusCheckinGoalEntity?, name: String, dailyTargetMinutes: Int) {
        viewModelScope.launch {
            val order = existing?.sortOrder ?: _ui.value.checkinGoals.size
            val id = repository.saveCheckinGoal(
                FocusCheckinGoalEntity(
                    id = existing?.id ?: 0L,
                    name = name,
                    dailyTargetMinutes = dailyTargetMinutes,
                    sortOrder = order,
                    createdAt = existing?.createdAt ?: 0L
                )
            )
            if (existing == null) {
                controller.updateConfig { it.copy(selectedCheckinGoalId = id, freeNoCheckin = false) }
            }
            controller.emitMessage(if (existing == null) "已新建每日打卡" else "已更新每日打卡")
        }
    }

    fun deleteCheckinGoal(id: Long) {
        viewModelScope.launch {
            repository.deleteCheckinGoal(id)
            if (_ui.value.config.selectedCheckinGoalId == id) {
                controller.updateConfig { it.copy(selectedCheckinGoalId = null) }
            }
            controller.emitMessage("已删除打卡项（历史记录保留）")
        }
    }

    fun dismissCheckIn() = controller.dismissCheckInPrompt()

    fun confirmCheckIn() = viewModelScope.launch { controller.confirmCheckInPrompt() }

    fun dismissReflection() = controller.dismissReflectionPrompt()

    fun submitReflection(reflection: String?, completeCheckIn: Boolean) = viewModelScope.launch {
        controller.submitReflectionPrompt(reflection, completeCheckIn)
    }

    fun dismissScoutDone() = controller.dismissScoutDonePrompt()

    fun addManualSession(
        startedAtMillis: Long,
        durationMillis: Long,
        checkinGoalIds: List<Long>,
        label: String?,
        linked: FocusLinkedItem?
    ) = viewModelScope.launch {
        controller.addManualSession(startedAtMillis, durationMillis, checkinGoalIds, label, linked)
    }

    fun deleteSession(id: Long) = viewModelScope.launch { controller.deleteSession(id) }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
