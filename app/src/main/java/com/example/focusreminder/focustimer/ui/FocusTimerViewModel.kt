package com.example.focusreminder.focustimer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainNodeEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.focus.preset.TimetableFocusLink
import com.example.focusreminder.focustimer.data.AppMonitorMode
import com.example.focusreminder.focustimer.data.ChainNodeSummary
import com.example.focusreminder.focustimer.data.ChainTreeSnapshot
import com.example.focusreminder.focustimer.data.CheckinGoalProgress
import com.example.focusreminder.focustimer.data.FocusChainTreeLogic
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
    val tasks: List<FocusLinkedItem> = emptyList(),
    val todos: List<FocusLinkedItem> = emptyList(),
    val assignments: List<FocusLinkedItem> = emptyList()
)

data class FocusTimerUiState(
    val config: FocusTimerConfig = FocusTimerConfig(),
    val runtime: FocusTimerRuntimeState = FocusTimerRuntimeState(),
    val activeChain: FocusChainEntity? = null,
    val archivedChains: List<FocusChainEntity> = emptyList(),
    val chainNodes: List<FocusChainNodeEntity> = emptyList(),
    val chainTree: ChainTreeSnapshot = ChainTreeSnapshot(),
    val selectedNodeId: Long? = null,
    val handoffReflection: String? = null,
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

    val selectedNode: ChainNodeSummary?
        get() = selectedNodeId?.let { chainTree.nodesById[it] } ?: chainTree.root

    val isChainTimerBusy: Boolean
        get() = runtime.track == TimerTrack.CHAIN &&
            (runtime.status.isActiveOrPending || runtime.pendingBreakPhase != null)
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
        val activeChainFlow = repository.observeActiveChain()
        val archivedChainsFlow = repository.observeArchivedChains()
        val activeChainIdFlow = activeChainFlow.map { it?.id }.distinctUntilChanged()
        val nodesFlow = activeChainIdFlow.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeNodesByChain(id)
        }
        val precedentsFlow = activeChainIdFlow.flatMapLatest { id ->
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

        val chainDataFlow = combine(
            activeChainFlow,
            archivedChainsFlow,
            nodesFlow,
            precedentsFlow
        ) { activeChain, archivedChains, nodes, precedents ->
            Quad(activeChain, archivedChains, nodes, precedents)
        }

        val dataFlow = combine(
            repository.observeAllSessions(),
            chainDataFlow,
            repository.observeCheckinGoals()
        ) { sessions, chainData, goals ->
            Triple(sessions, chainData, goals)
        }

        viewModelScope.launch {
            combine(coreFlow, dataFlow) { core, data ->
                val (config, runtime, presetState, prompts) = core
                val (checkIn, reflection, scoutDone) = prompts
                val (sessions, chainData, goals) = data
                val (activeChain, archivedChains, nodes, precedents) = chainData
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val todayList = sessions.filter { s ->
                    Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate() == today
                }
                val completedToday = todayList.filter {
                    it.status == FocusTimerSessionEntity.STATUS_COMPLETED
                }
                val activeBlacklistCount = presetState.activePreset?.rules?.count { it.enabled } ?: 0
                val tree = FocusChainTreeLogic.buildTreeSnapshot(nodes, sessions, activeChain?.id)
                val resolvedSelectedId = FocusChainTreeLogic.resolveSelectedNodeId(
                    snapshot = tree,
                    currentSelectedId = activeChain?.selectedNodeId,
                    hideCompleted = config.hideCompletedNodes
                )
                val handoff = FocusChainTreeLogic.findHandoffReflection(
                    sessions = sessions,
                    chainId = activeChain?.id,
                    nodeId = resolvedSelectedId
                )
                _ui.value.copy(
                    config = config,
                    runtime = runtime,
                    activeChain = activeChain,
                    archivedChains = archivedChains,
                    chainNodes = nodes,
                    chainTree = tree,
                    selectedNodeId = resolvedSelectedId,
                    handoffReflection = handoff,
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
     * 消费来自 AI 助手或外部编辑弹窗的预填草稿请求（v2.17.0 方案 B）：
     * 仅预填视图/自由计时参数/草稿标签与绑定事项，不自动开表、不覆写专注链默认配置。
     */
    fun applyPrefill(request: FocusTimerPrefillRequest) {
        val runtime = controller.runtime.value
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

        viewModelScope.launch {
            val baseCfg = controller.config.value.effective()
            val targetTrack = when {
                request.intent == FocusPrepareIntent.RESERVE -> TimerTrack.CHAIN
                request.track != null -> request.track
                else -> baseCfg.lastTrack
            }
            val needsGoalLookup = targetTrack == TimerTrack.FREE && request.checkinGoalId != null
            val validGoalId = if (needsGoalLookup) {
                val goals = _ui.value.checkinGoals.ifEmpty {
                    runCatching { repository.loadAllCheckinGoals() }.getOrDefault(emptyList())
                }
                request.checkinGoalId?.takeIf { id -> goals.any { it.id == id } }
            } else null

            val shouldUpdateConfig = targetTrack != baseCfg.lastTrack || (
                targetTrack == TimerTrack.FREE && (
                    request.freeNoCheckin != null ||
                        validGoalId != null ||
                        request.freeMode != null ||
                        request.focusMinutes != null
                    )
                )
            if (shouldUpdateConfig) {
                controller.updateConfig { cfg ->
                    var next = cfg.copy(lastTrack = targetTrack)
                    if (targetTrack == TimerTrack.FREE) {
                        if (request.freeNoCheckin != null) {
                            next = next.copy(freeNoCheckin = request.freeNoCheckin)
                        }
                        if (validGoalId != null) {
                            next = next.copy(selectedCheckinGoalId = validGoalId, freeNoCheckin = false)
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
            }
            if (request.label != null || request.linkedItem != null) {
                _ui.update { cur ->
                    cur.copy(
                        draftLabel = request.label?.trim().orEmpty(),
                        draftLinked = request.linkedItem
                    )
                }
            }
            val missingChain = if (targetTrack == TimerTrack.CHAIN) {
                (_ui.value.activeChain ?: runCatching { repository.loadActiveChain() }.getOrNull()) == null
            } else false
            when (request.intent) {
                FocusPrepareIntent.SCOUT ->
                    controller.emitMessage("已填好侦查草稿，点击「${baseCfg.scoutMinutes} 分钟侦查」开始")
                FocusPrepareIntent.RESERVE ->
                    controller.emitMessage(
                        if (missingChain) "请先新建专注链后再预约"
                        else "已填好预约草稿，点击「预约 ${baseCfg.reservationMinutes} 分钟后」开始"
                    )
                FocusPrepareIntent.START_FOCUS ->
                    controller.emitMessage(
                        if (missingChain) "请先新建专注链后再开始"
                        else "已填好专注草稿，确认后点击开始"
                    )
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
                val dateFmt = DateTimeFormatter.ofPattern("M/d", Locale.getDefault())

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

                val tasks = runCatching { container.calendarRepository.allTasks() }
                    .getOrDefault(emptyList())
                    .filter { it.enabled && it.completedAt == null }
                    .sortedBy { it.dueAt ?: Long.MAX_VALUE }
                    .take(30)
                    .map { t ->
                        FocusLinkedItem(
                            type = FocusTimerSessionEntity.LINK_TASK,
                            id = t.id,
                            title = t.title,
                            subtitle = t.dueAt?.let { due ->
                                val zdt = Instant.ofEpochMilli(due).atZone(zone)
                                if (t.allDay) "${zdt.format(dateFmt)} · 全天" else "截止 ${zdt.format(timeFmt)}"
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

                FocusLinkableOptions(
                    events = events,
                    tasks = tasks,
                    todos = todos,
                    assignments = assignments
                )
            }
            _ui.update { it.copy(linkable = loaded) }
        }
    }

    fun startChainFocus() {
        val current = _ui.value
        val chain = current.activeChain
        val selected = current.selectedNode
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        viewModelScope.launch {
            if (chain == null) {
                controller.emitMessage("请先新建专注链")
                return@launch
            }
            if (selected != null && !selected.isLeaf) {
                controller.emitMessage("请选择末端叶子节点后再开始专注")
                return@launch
            }
            controller.startChainFocus(
                chain = chain,
                label = label,
                linked = linked,
                nodeId = selected?.id,
                nodeTitle = selected?.title
            )
        }
    }

    fun startReservation() {
        val current = _ui.value
        val chain = current.activeChain
        val selected = current.selectedNode
        val label = current.draftLabel.ifBlank { current.runtime.label.orEmpty() }.takeIf { it.isNotBlank() }
        val linked = current.draftLinked ?: current.runtime.toLinkedItem()
        viewModelScope.launch {
            if (chain == null) {
                controller.emitMessage("请先新建专注链")
                return@launch
            }
            if (selected != null && !selected.isLeaf) {
                controller.emitMessage("请选择末端叶子节点后再预约")
                return@launch
            }
            controller.startReservation(
                chain = chain,
                label = label,
                linked = linked,
                nodeId = selected?.id,
                nodeTitle = selected?.title
            )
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
        val chainId = if (track == TimerTrack.CHAIN) current.activeChain?.id else null
        val selected = if (track == TimerTrack.CHAIN) current.selectedNode else null
        viewModelScope.launch {
            controller.startScout(
                track = track,
                checkinGoalIds = goalIds,
                label = label,
                linked = linked,
                chainId = chainId,
                nodeId = selected?.id,
                nodeTitle = selected?.title
            )
        }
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
        checkinGoalIds: List<Long>,
        strictDisciplineEnabled: Boolean? = null
    ) {
        viewModelScope.launch {
            val base = _ui.value.activeChain
            if (base == null) {
                controller.emitMessage("暂无进行中的专注链")
                return@launch
            }
            val cleanName = name.trim().ifBlank { "未命名专注链" }
            repository.saveChain(
                base.copy(
                    name = cleanName,
                    cue = cue.trim().takeIf { it.isNotEmpty() },
                    defaultMode = defaultMode.toEntityMode(),
                    defaultDurationMinutes = defaultDurationMinutes.coerceIn(1, 240),
                    checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(checkinGoalIds),
                    strictDisciplineEnabled = strictDisciplineEnabled ?: base.strictDisciplineEnabled
                )
            )
            if (cleanName != base.name) {
                val rootNode = _ui.value.chainTree.root?.entity
                if (rootNode != null && rootNode.title != cleanName) {
                    repository.upsertNode(rootNode.copy(title = cleanName))
                }
            }
            controller.emitMessage("已更新专注链设置")
        }
    }

    // ===== 专注链树与叶子步骤清单（v2.18.0）=====

    fun setHideCompletedNodes(hide: Boolean) {
        val current = _ui.value
        viewModelScope.launch {
            controller.updateConfig { it.copy(hideCompletedNodes = hide) }
            val chain = current.activeChain ?: return@launch
            val resolved = FocusChainTreeLogic.resolveSelectedNodeId(
                snapshot = current.chainTree,
                currentSelectedId = chain.selectedNodeId,
                hideCompleted = hide
            )
            if (resolved != chain.selectedNodeId) {
                repository.updateSelectedNode(chain.id, resolved)
            }
        }
    }

    fun createChain(
        name: String,
        cue: String,
        defaultMode: TimerMode,
        defaultDurationMinutes: Int,
        checkinGoalIds: List<Long>,
        strictDisciplineEnabled: Boolean
    ) {
        viewModelScope.launch {
            val created = repository.createChainWithRoot(
                name = name,
                cue = cue.trim().takeIf { it.isNotEmpty() },
                defaultMode = defaultMode.toEntityMode(),
                defaultDurationMinutes = defaultDurationMinutes.coerceIn(1, 240),
                checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(checkinGoalIds),
                strictDisciplineEnabled = strictDisciplineEnabled
            )
            if (created == null) {
                controller.emitMessage("已有进行中的专注链，请先结链")
            } else {
                controller.emitMessage("已新建专注链")
            }
        }
    }

    fun archiveActiveChain(completed: Boolean) {
        val current = _ui.value
        val chain = current.activeChain ?: return
        viewModelScope.launch {
            if (current.isChainTimerBusy) {
                controller.emitMessage("计时、预约或待裁决中，暂不能结链")
                return@launch
            }
            val ok = repository.archiveChain(chain.id, completed)
            if (ok) {
                controller.emitMessage(if (completed) "已结链并归档" else "已放弃并归档")
            }
        }
    }

    fun deleteArchivedChain(chainId: Long) {
        viewModelScope.launch {
            repository.deleteArchivedChain(chainId)
            controller.emitMessage("已删除归档")
        }
    }

    suspend fun loadArchivedChainSnapshot(chainId: Long): ChainTreeSnapshot = withContext(Dispatchers.IO) {
        val nodes = repository.loadNodesByChain(chainId)
        FocusChainTreeLogic.buildTreeSnapshot(nodes, _ui.value.allSessions, chainId)
    }

    fun selectNode(nodeId: Long) {
        val chain = _ui.value.activeChain ?: return
        if (nodeId !in _ui.value.chainTree.nodesById) return
        viewModelScope.launch {
            repository.updateSelectedNode(chain.id, nodeId)
        }
    }

    fun selectNextIncompleteLeaf() {
        val current = _ui.value
        val chain = current.activeChain ?: return
        val nextId = FocusChainTreeLogic.nextIncompleteLeaf(current.chainTree, current.selectedNodeId)
        viewModelScope.launch {
            if (nextId != null) {
                repository.updateSelectedNode(chain.id, nextId)
                val title = current.chainTree.nodesById[nextId]?.title.orEmpty()
                controller.emitMessage("已切至「$title」")
            } else {
                controller.emitMessage("全部节点已完成")
            }
        }
    }

    fun addChildNode(parentId: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val current = _ui.value
        val chain = current.activeChain ?: return
        viewModelScope.launch {
            if (!FocusChainTreeLogic.canAddChildTo(current.chainTree, parentId)) {
                controller.emitMessage("导图最多支持 ${FocusChainTreeLogic.MAX_DEPTH} 层，可在叶子内添加步骤清单")
                return@launch
            }
            val siblingsCount = current.chainTree.nodesById[parentId]?.childIds?.size ?: 0
            val newId = repository.upsertNode(
                FocusChainNodeEntity(
                    chainId = chain.id,
                    parentId = parentId,
                    title = clean,
                    sortOrder = siblingsCount
                )
            )
            repository.updateSelectedNode(chain.id, newId)
            controller.emitMessage("已添加子节点")
        }
    }

    fun addSiblingNode(nodeId: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val current = _ui.value
        val chain = current.activeChain ?: return
        viewModelScope.launch {
            val target = current.chainTree.nodesById[nodeId] ?: return@launch
            val parentId = target.parentId
            if (parentId == null || !FocusChainTreeLogic.canAddSiblingOf(current.chainTree, nodeId)) {
                controller.emitMessage("根节点不能添加同级节点")
                return@launch
            }
            val siblingsCount = current.chainTree.nodesById[parentId]?.childIds?.size ?: 0
            val newId = repository.upsertNode(
                FocusChainNodeEntity(
                    chainId = chain.id,
                    parentId = parentId,
                    title = clean,
                    sortOrder = siblingsCount
                )
            )
            repository.updateSelectedNode(chain.id, newId)
            controller.emitMessage("已添加同级节点")
        }
    }

    fun renameNode(nodeId: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val current = _ui.value
        val chain = current.activeChain ?: return
        val node = current.chainTree.nodesById[nodeId] ?: return
        viewModelScope.launch {
            repository.upsertNode(node.entity.copy(title = clean))
            if (node.isRoot && chain.name != clean) {
                repository.saveChain(chain.copy(name = clean))
            }
            controller.emitMessage("已重命名节点")
        }
    }

    fun toggleNodeCompleted(nodeId: Long) {
        val current = _ui.value
        val chain = current.activeChain ?: return
        val target = current.chainTree.nodesById[nodeId] ?: return
        viewModelScope.launch {
            if (!target.isLeaf) {
                controller.emitMessage("分支进度由子节点自动汇总")
                return@launch
            }
            val now = System.currentTimeMillis()
            val markingDone = !target.isCompleted
            val updatedEntity = target.entity.copy(
                completedAt = if (markingDone) now else null,
                updatedAt = now
            )
            repository.upsertNode(updatedEntity)
            if (markingDone && current.selectedNodeId == nodeId) {
                val updatedNodes = current.chainNodes.map { if (it.id == nodeId) updatedEntity else it }
                val after = FocusChainTreeLogic.buildTreeSnapshot(updatedNodes, current.allSessions, chain.id)
                val nextId = FocusChainTreeLogic.nextIncompleteLeaf(after, nodeId)
                repository.updateSelectedNode(chain.id, nextId ?: after.rootId)
                if (nextId != null) {
                    val nextTitle = after.nodesById[nextId]?.title.orEmpty()
                    controller.emitMessage("已完成「${target.title}」，切至「$nextTitle」")
                } else {
                    controller.emitMessage("已完成「${target.title}」，全部节点已完成")
                }
            } else {
                controller.emitMessage(if (markingDone) "已标记完成" else "已撤销完成")
            }
        }
    }

    fun deleteNode(nodeId: Long) {
        val current = _ui.value
        val chain = current.activeChain ?: return
        val target = current.chainTree.nodesById[nodeId] ?: return
        viewModelScope.launch {
            if (target.isRoot) {
                controller.emitMessage("根节点不可删除，如需结束请结链")
                return@launch
            }
            val subtreeIds = FocusChainTreeLogic.collectSubtreeIds(current.chainNodes, nodeId).toSet()
            val runningNodeId = if (current.isChainTimerBusy) current.runtime.nodeId else null
            if (runningNodeId != null && runningNodeId in subtreeIds) {
                controller.emitMessage("该节点正在计时、预约或待裁决，暂不可删除")
                return@launch
            }
            repository.deleteNodeSubtree(chain.id, nodeId)
            if (current.selectedNodeId in subtreeIds) {
                val remaining = current.chainNodes.filterNot { it.id in subtreeIds }
                val after = FocusChainTreeLogic.buildTreeSnapshot(remaining, current.allSessions, chain.id)
                val fallback = target.parentId?.takeIf { it in after.nodesById } ?: after.rootId
                repository.updateSelectedNode(chain.id, fallback)
            }
            controller.emitMessage("已删除节点")
        }
    }

    fun addChecklistItem(nodeId: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val target = _ui.value.chainTree.nodesById[nodeId] ?: return
        if (!target.isLeaf) return
        viewModelScope.launch {
            val nextList = target.checklist + FocusChainTreeLogic.newChecklistItem(clean, target.checklist.size)
            repository.upsertNode(
                target.entity.copy(checklistJson = FocusChainTreeLogic.encodeChecklist(nextList))
            )
        }
    }

    fun toggleChecklistItem(nodeId: Long, itemId: String) {
        val target = _ui.value.chainTree.nodesById[nodeId] ?: return
        if (!target.isLeaf) return
        viewModelScope.launch {
            val nextList = FocusChainTreeLogic.toggleChecklistItem(target.checklist, itemId)
            repository.upsertNode(
                target.entity.copy(checklistJson = FocusChainTreeLogic.encodeChecklist(nextList))
            )
        }
    }

    fun updateChecklistItemText(nodeId: Long, itemId: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val target = _ui.value.chainTree.nodesById[nodeId] ?: return
        if (!target.isLeaf) return
        viewModelScope.launch {
            val nextList = FocusChainTreeLogic.updateChecklistItemText(target.checklist, itemId, clean)
            repository.upsertNode(
                target.entity.copy(checklistJson = FocusChainTreeLogic.encodeChecklist(nextList))
            )
        }
    }

    fun removeChecklistItem(nodeId: Long, itemId: String) {
        val target = _ui.value.chainTree.nodesById[nodeId] ?: return
        if (!target.isLeaf) return
        viewModelScope.launch {
            val nextList = FocusChainTreeLogic.removeChecklistItem(target.checklist, itemId)
            repository.upsertNode(
                target.entity.copy(checklistJson = FocusChainTreeLogic.encodeChecklist(nextList))
            )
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

    fun submitReflection(
        reflection: String?,
        completeCheckIn: Boolean,
        completeNode: Boolean = false
    ) = viewModelScope.launch {
        controller.submitReflectionPrompt(reflection, completeCheckIn, completeNode)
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
