package com.example.focusreminder.focustimer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.ai.AiAssistantNavigation
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.ui.CollapsibleCard
import com.example.focusreminder.core.ui.DurationPickerDialog
import com.example.focusreminder.focustimer.data.AppMonitorMode
import com.example.focusreminder.focustimer.data.ChainNodeRole
import com.example.focusreminder.focustimer.data.ChainNodeSummary
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.PauseKind
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerPhase
import com.example.focusreminder.focustimer.data.TimerStatus
import com.example.focusreminder.focustimer.data.TimerTrack
import kotlinx.coroutines.delay

@Composable
fun FocusTimerScreen(
    viewModel: FocusTimerViewModel = viewModel()
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val view = LocalView.current

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showBindDialog by remember { mutableStateOf(false) }
    var showPresetDialog by remember { mutableStateOf(false) }
    var showCustomDuration by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showPrecedentDialog by remember { mutableStateOf(false) }
    var showChainEditor by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showEmptyWhitelistPrompt by remember { mutableStateOf(false) }
    var readyConfirmTrack by remember { mutableStateOf<TimerTrack?>(null) }
    var showFreeAbandonConfirm by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<FocusCheckinGoalEntity?>(null) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<FocusTimerSessionEntity?>(null) }
    var settingsExpanded by rememberSaveable { mutableStateOf(false) }
    var showCreateChainDialog by remember { mutableStateOf(false) }
    var showArchivedChainsDialog by remember { mutableStateOf(false) }
    var showExpandedMindmap by remember { mutableStateOf(false) }
    var showChainHeaderMenu by remember { mutableStateOf(false) }
    var finishChainCompleted by remember { mutableStateOf<Boolean?>(null) }
    var nodeEditorRequest by remember { mutableStateOf<NodeEditorRequest?>(null) }
    var deleteNodeTarget by remember { mutableStateOf<ChainNodeSummary?>(null) }
    var quickStepTargetNodeId by remember { mutableStateOf<Long?>(null) }

    val runtime = ui.runtime
    val config = ui.config
    val chain = ui.activeChain
    val effectiveTrack = ui.effectiveTrack
    val selectedNode = ui.selectedNode
    val runningChainNodeId = if (ui.isChainTimerBusy) runtime.nodeId else null
    val runningNode = runningChainNodeId?.let { ui.chainTree.nodesById[it] }
    val canStartSelectedChainNode = chain != null && (selectedNode == null || selectedNode.isLeaf)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMillis = System.currentTimeMillis()
                viewModel.onResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 屏幕常亮：仅在开启开关且计时运行中生效
    val keepOn = config.keepScreenOn && runtime.status == TimerStatus.RUNNING
    DisposableEffect(view, keepOn) {
        val prev = view.keepScreenOn
        if (keepOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }

    // UI 500ms 刷新读数（覆盖运行、预约、暂停缓冲倒计时）
    LaunchedEffect(
        runtime.status,
        runtime.segmentStartedAtMillis,
        runtime.targetDurationMillis,
        runtime.reservationEndAtMillis,
        runtime.pausedAtMillis,
        runtime.leaveStartedAtMillis
    ) {
        if (!runtime.status.isActiveOrPending || runtime.status.isPendingVerdict) {
            nowMillis = System.currentTimeMillis()
            return@LaunchedEffect
        }
        while (true) {
            val now = System.currentTimeMillis()
            nowMillis = now
            val alarmAt = FocusTimerLogic.nextAlarmAtMillis(runtime, config)
            if (alarmAt != null && now >= alarmAt) {
                viewModel.tickReconcile()
            }
            delay(500L)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val externalPrefill by FocusTimerNavigation.prefillRequest.collectAsStateWithLifecycle()
    LaunchedEffect(externalPrefill) {
        externalPrefill?.let { req ->
            viewModel.applyPrefill(req)
            FocusTimerNavigation.consume()
        }
    }

    val isIdle = runtime.status == TimerStatus.IDLE
    val hasPendingBreak = isIdle && runtime.pendingBreakPhase != null
    val isSetupVisible = isIdle && !hasPendingBreak
    val isActiveFocus = (runtime.status == TimerStatus.RUNNING || runtime.status == TimerStatus.PAUSED) &&
        !runtime.phase.isBreak

    val subtitle = if (ui.todayCompletedCount == 0) {
        "今天还没有完成专注"
    } else {
        "今日已专注 ${formatFocusDurationShort(ui.todayCompletedMillis)} · ${ui.todayCompletedCount} 次"
    }

    val linkedPresetName = remember(ui.presets, config.linkedPresetId) {
        if (config.linkedPresetId == null) "不联动"
        else ui.presets.firstOrNull { it.id == config.linkedPresetId }?.name ?: "不联动"
    }

    val draftTargetLabel = remember(ui.draftLabel, ui.draftLinked) {
        when {
            ui.draftLinked != null && ui.draftLabel.isNotBlank() ->
                "${ui.draftLabel} · ${ui.draftLinked!!.title}"
            ui.draftLinked != null ->
                "${ui.draftLinked!!.typeLabel()} · ${ui.draftLinked!!.title}"
            ui.draftLabel.isNotBlank() -> ui.draftLabel
            else -> "添加标签 / 绑定事项"
        }
    }

    val currentIdleMode = if (effectiveTrack == TimerTrack.CHAIN) {
        TimerMode.fromEntityMode(chain?.defaultMode)
    } else {
        config.freeMode
    }

    val needAutoMonitorWarning = config.isAutoMonitorEnabledFor(effectiveTrack) && !ui.accessibilityRunning

    fun requestStartFocus(track: TimerTrack, skipWhitelistPrompt: Boolean = false) {
        if (track == TimerTrack.CHAIN && !skipWhitelistPrompt) {
            val needPrompt = config.chainAutoMonitorEnabled &&
                config.monitorMode == AppMonitorMode.WHITELIST &&
                config.whitelistPackages.isEmpty() &&
                !config.emptyWhitelistPrompted
            if (needPrompt) {
                showEmptyWhitelistPrompt = true
                return
            }
        }
        if (config.isReadyConfirmEnabledFor(track)) {
            readyConfirmTrack = track
        } else if (track == TimerTrack.CHAIN) {
            viewModel.startChainFocus()
        } else {
            viewModel.startFreeFocus()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶栏（保留 ✨ AI 助手入口；应急手动暂停/放弃收进右上角 ⋮ 菜单；底部不新增常驻栏位）
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "专注",
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { showGuideDialog = true }
                            )
                        )
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isActiveFocus) {
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "更多操作")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                if (runtime.status == TimerStatus.RUNNING) {
                                    DropdownMenuItem(
                                        text = { Text("手动暂停计时") },
                                        leadingIcon = { Icon(Icons.Outlined.Pause, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.pauseManual()
                                        }
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("继续专注计时") },
                                        leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.resume()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("放弃本次专注", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Outlined.Stop, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        if (runtime.isScout || (runtime.track == TimerTrack.CHAIN && runtime.strictDiscipline)) {
                                            // 侦查任务直接结束；严格纪律专注链进「下必为例」裁决弹窗
                                            viewModel.abandon()
                                        } else {
                                            showFreeAbandonConfirm = true
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        IconButton(onClick = { showPrecedentDialog = true }) {
                            Icon(Icons.Outlined.Gavel, contentDescription = "判例库")
                        }
                        IconButton(onClick = {
                            viewModel.refreshLinkableOptions()
                            showManualDialog = true
                        }) {
                            Icon(Icons.Outlined.Add, contentDescription = "补录专注")
                        }
                        IconButton(onClick = { showHistoryDialog = true }) {
                            Icon(Icons.Outlined.History, contentDescription = "专注历史")
                        }
                    }
                    IconButton(onClick = { AiAssistantNavigation.openNewSession(AiContextTab.FOCUS) }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                    }
                }
            }

            // 无障碍未运行提示（不停表、不误判违规，仅提示去开启）
            if (needAutoMonitorWarning) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "无障碍服务未运行，自动暂停暂不生效。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                runCatching { context.startActivity(MonitorAccessibilityService.settingsIntent()) }
                            }) {
                                Text("去开启")
                            }
                        }
                    }
                }
            }

            // 顶部双系统切换（空闲时可切）
            if (isSetupVisible) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = effectiveTrack == TimerTrack.CHAIN,
                            onClick = { viewModel.setTrack(TimerTrack.CHAIN) },
                            label = { Text("专注链") }
                        )
                        FilterChip(
                            selected = effectiveTrack == TimerTrack.FREE,
                            onClick = { viewModel.setTrack(TimerTrack.FREE) },
                            label = { Text("每日打卡") }
                        )
                    }
                }
            }

            // 专注链视图（空闲态：无活跃链时展示空态；有活跃链时展示头部摘要 + 折叠态导图 + 当前节点与清单）
            if (isSetupVisible && effectiveTrack == TimerTrack.CHAIN && chain == null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "还没有进行中的专注链",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "一次专注一条主线，用导图拆解，在叶子内列步骤打勾。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showCreateChainDialog = true },
                                modifier = Modifier.fillMaxWidth(0.72f)
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("新建专注链")
                            }
                            if (ui.archivedChains.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showArchivedChainsDialog = true },
                                    modifier = Modifier.fillMaxWidth(0.72f)
                                ) {
                                    Icon(Icons.Outlined.Archive, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("查看归档（${ui.archivedChains.size}）")
                                }
                            }
                            TextButton(onClick = viewModel::startScout) {
                                Text("${config.scoutMinutes} 分钟侦查")
                            }
                        }
                    }
                }
            }

            if (isSetupVisible && effectiveTrack == TimerTrack.CHAIN && chain != null) {
                item {
                    val linkedGoalIds = FocusTimerLogic.parseGoalIds(chain.checkinGoalIdsJson).toSet()
                    val linkedGoalNames = ui.checkinGoals.filter { it.id in linkedGoalIds }.map { it.name }
                    val modeText = if (TimerMode.fromEntityMode(chain.defaultMode) == TimerMode.POMODORO) {
                        "倒计时 ${chain.defaultDurationMinutes} 分钟"
                    } else "正计时"
                    val tree = ui.chainTree
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    chain.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { showChainEditor = true },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "编辑专注链", modifier = Modifier.size(18.dp))
                                }
                                Box {
                                    IconButton(
                                        onClick = { showChainHeaderMenu = true },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Outlined.MoreVert, contentDescription = "专注链操作", modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showChainHeaderMenu,
                                        onDismissRequest = { showChainHeaderMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("结链完成") },
                                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, null) },
                                            onClick = {
                                                showChainHeaderMenu = false
                                                finishChainCompleted = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("放弃专注链", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Outlined.Stop, null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showChainHeaderMenu = false
                                                finishChainCompleted = false
                                            }
                                        )
                                        if (ui.archivedChains.isNotEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text("查看归档（${ui.archivedChains.size}）") },
                                                leadingIcon = { Icon(Icons.Outlined.Archive, null) },
                                                onClick = {
                                                    showChainHeaderMenu = false
                                                    showArchivedChainsDialog = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                "进度 ${tree.leafDone}/${tree.leafTotal} 节 · 累计 ${formatFocusDurationShort(tree.totalMillis)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            if (chain.strictDisciplineEnabled) {
                                Text(
                                    "严格纪律 · 主链 #${chain.mainCount} · 预约链 #${chain.auxCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (!chain.cue.isNullOrBlank()) {
                                Text(
                                    "指令提示：${chain.cue}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "$modeText · 计入打卡：${if (linkedGoalNames.isEmpty()) "不计入" else linkedGoalNames.joinToString("、")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    CollapsedMindmapCard(
                        snapshot = ui.chainTree,
                        selectedNodeId = ui.selectedNodeId,
                        hideCompleted = config.hideCompletedNodes,
                        runningNodeId = runningChainNodeId,
                        onToggleHideCompleted = viewModel::setHideCompletedNodes,
                        onExpand = { showExpandedMindmap = true },
                        onSelectNode = viewModel::selectNode,
                        onAddChild = { nodeEditorRequest = NodeEditorRequest.AddChild(it) },
                        onAddSibling = { nodeEditorRequest = NodeEditorRequest.AddSibling(it) },
                        onEditNode = { nodeEditorRequest = NodeEditorRequest.Rename(it) },
                        onToggleComplete = { viewModel.toggleNodeCompleted(it.id) },
                        onDeleteNode = { deleteNodeTarget = it },
                        onRequestFinishChain = { finishChainCompleted = true }
                    )
                }

                if (selectedNode != null) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            selectedNode.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val roleMeta = buildString {
                                            append(
                                                when {
                                                    selectedNode.role == ChainNodeRole.ROOT && selectedNode.isLeaf -> "当前节点（根）"
                                                    selectedNode.role == ChainNodeRole.ROOT -> "根节点 · ${selectedNode.leafDone}/${selectedNode.leafTotal} 节"
                                                    selectedNode.role == ChainNodeRole.BRANCH -> "分支 · ${selectedNode.leafDone}/${selectedNode.leafTotal} 节"
                                                    selectedNode.isCompleted -> "已完成节点"
                                                    else -> "当前节点"
                                                }
                                            )
                                            append(" · ")
                                            append(formatFocusDurationShort(selectedNode.totalMillis))
                                            if (!selectedNode.isLeaf && selectedNode.ownMillis > 0L) {
                                                append("（含拆前 ${formatFocusDurationShort(selectedNode.ownMillis)}）")
                                            }
                                        }
                                        Text(
                                            roleMeta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (selectedNode.isLeaf) {
                                        TextButton(onClick = { viewModel.toggleNodeCompleted(selectedNode.id) }) {
                                            Text(if (selectedNode.isCompleted) "撤销完成" else "标记完成")
                                        }
                                    }
                                }

                                if (!selectedNode.isLeaf) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "分支节点不可直接计时，请选择末端叶子。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = viewModel::selectNextIncompleteLeaf) {
                                                Text("选下一节")
                                            }
                                        }
                                    }
                                }

                                FocusChainChecklistSection(
                                    node = selectedNode,
                                    readOnly = !selectedNode.isLeaf,
                                    compact = false,
                                    onAddItem = { viewModel.addChecklistItem(selectedNode.id, it) },
                                    onToggleItem = { viewModel.toggleChecklistItem(selectedNode.id, it) },
                                    onEditItem = { id, text -> viewModel.updateChecklistItemText(selectedNode.id, id, text) },
                                    onRemoveItem = { viewModel.removeChecklistItem(selectedNode.id, it) },
                                    onMarkNodeCompleted = { viewModel.toggleNodeCompleted(selectedNode.id) }
                                )
                            }
                        }
                    }
                }
            }

            // 每日打卡视图顶部火焰卡片（空闲态）
            if (isSetupVisible && effectiveTrack == TimerTrack.FREE) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ui.checkinGoals.forEach { goal ->
                                    val selected = !config.freeNoCheckin && ui.selectedGoalProgress?.goal?.id == goal.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.setSelectedCheckinGoal(goal.id, false) },
                                        label = { Text(goal.name) }
                                    )
                                }
                                FilterChip(
                                    selected = config.freeNoCheckin,
                                    onClick = { viewModel.setSelectedCheckinGoal(config.selectedCheckinGoalId, true) },
                                    label = { Text("不计入") }
                                )
                                AssistChip(
                                    onClick = {
                                        editingGoal = null
                                        showGoalDialog = true
                                    },
                                    label = { Text("新建") },
                                    leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) }
                                )
                            }

                            val progress = ui.selectedGoalProgress
                            if (!config.freeNoCheckin && progress != null) {
                                val flameTint = when {
                                    progress.todayCompleted -> MaterialTheme.colorScheme.primary
                                    progress.streakDays > 0 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Outlined.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = flameTint,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "连胜 ${progress.streakDays} 天",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val statusText = if (progress.todayCompleted) {
                                            "今日已达标（${formatFocusDurationShort(progress.todayMillis)} / ${progress.goal.dailyTargetMinutes}分）"
                                        } else {
                                            "今日还差 ${formatFocusDurationShort(progress.remainingMillis)}（${formatFocusDurationShort(progress.todayMillis)} / ${progress.goal.dailyTargetMinutes}分）"
                                        }
                                        Text(
                                            statusText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editingGoal = progress.goal
                                            showGoalDialog = true
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "编辑打卡项", modifier = Modifier.size(18.dp))
                                    }
                                }
                                val segments = FocusTimerLogic.computeSegmentedProgress(
                                    todayMillis = progress.todayMillis,
                                    targetMillis = progress.targetMillis
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    segments.forEach { segFill ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(3.5.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            if (segFill > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(segFill)
                                                        .background(MaterialTheme.colorScheme.primary)
                                                )
                                            }
                                        }
                                    }
                                }
                                val dayLabels = listOf("一", "二", "三", "四", "五", "六", "日")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    dayLabels.forEachIndexed { idx, dLabel ->
                                        val done = progress.weekDaysCompleted.getOrElse(idx) { false }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (done) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.surfaceVariant
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    dLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (done) MaterialTheme.colorScheme.onPrimary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (config.freeNoCheckin) {
                                Text(
                                    "本次不计入每日打卡（仍计入统计）。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 主计时卡片（专注链空态时隐藏，保持首屏干净）
            if (!(isSetupVisible && effectiveTrack == TimerTrack.CHAIN && chain == null)) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val phaseText = when {
                            runtime.status == TimerStatus.RESERVING -> "预约中 · 请尽快开始"
                            hasPendingBreak && runtime.pendingBreakPhase == TimerPhase.LONG_BREAK ->
                                "专注完成 · 建议长休息"
                            hasPendingBreak -> "专注完成 · 建议短休息"
                            isIdle && effectiveTrack == TimerTrack.CHAIN ->
                                if (currentIdleMode == TimerMode.POMODORO) "准备专注（专注链 · 倒计时）" else "准备专注（专注链 · 正计时）"
                            isIdle && currentIdleMode == TimerMode.POMODORO -> "准备专注（番茄钟）"
                            isIdle -> "准备专注（正计时）"
                            runtime.isScout && runtime.status == TimerStatus.PAUSED -> "侦查 · 已暂停"
                            runtime.isScout -> "侦查中"
                            runtime.status == TimerStatus.PAUSED && runtime.phase.isBreak -> "休息 · 已暂停"
                            runtime.status == TimerStatus.PAUSED && runtime.pauseKind == PauseKind.AUTO -> "专注 · 已自动暂停"
                            runtime.status == TimerStatus.PAUSED -> "专注 · 已暂停"
                            runtime.phase == TimerPhase.LONG_BREAK -> "长休息中"
                            runtime.phase == TimerPhase.SHORT_BREAK -> "短休息中"
                            runtime.track == TimerTrack.CHAIN -> "专注链进行中"
                            else -> "专注中"
                        }
                        Text(
                            phaseText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (runtime.status == TimerStatus.RESERVING) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            fontWeight = FontWeight.SemiBold
                        )

                        // 进行中显示当前标签/事项/节点
                        if (!isIdle && (!runtime.linkedTitle.isNullOrBlank() || !runtime.label.isNullOrBlank() || !runtime.nodeTitle.isNullOrBlank())) {
                            Text(
                                runtime.displayTitle(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // 表盘读数
                        val (clockText, progress) = remember(runtime, config, chain, effectiveTrack, nowMillis) {
                            when {
                                runtime.status == TimerStatus.RESERVING -> {
                                    val rem = FocusTimerLogic.remainingMillis(runtime, nowMillis)
                                    val total = (runtime.reservationEndAtMillis - runtime.reservationStartedAtMillis)
                                        .coerceAtLeast(1L)
                                    FocusTimerLogic.formatClock(rem) to (rem.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                }
                                hasPendingBreak -> {
                                    val dur = FocusTimerLogic.phaseDurationMillis(runtime.pendingBreakPhase!!, config)
                                    FocusTimerLogic.formatClock(dur) to 1f
                                }
                                isIdle && currentIdleMode == TimerMode.POMODORO -> {
                                    val mins = if (effectiveTrack == TimerTrack.CHAIN) {
                                        chain?.defaultDurationMinutes ?: 25
                                    } else config.focusMinutes
                                    FocusTimerLogic.formatClock(mins * 60_000L) to 1f
                                }
                                isIdle -> "00:00" to 0f
                                FocusTimerLogic.isCountdown(runtime) -> {
                                    val rem = FocusTimerLogic.remainingMillis(runtime, nowMillis)
                                    val frac = if (runtime.targetDurationMillis > 0L) {
                                        (rem.toFloat() / runtime.targetDurationMillis.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    FocusTimerLogic.formatClock(rem) to frac
                                }
                                else -> {
                                    val elapsed = FocusTimerLogic.elapsedMillis(runtime, nowMillis)
                                    val ring = ((elapsed % 3_600_000L).toFloat() / 3_600_000f).coerceIn(0f, 1f)
                                    FocusTimerLogic.formatElapsedClock(elapsed) to ring
                                }
                            }
                        }

                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        val ringColor = if (runtime.phase.isBreak || hasPendingBreak || runtime.status == TimerStatus.RESERVING) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        }

                        Box(
                            modifier = Modifier.size(216.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val stroke = 10.dp.toPx()
                                val inset = stroke / 2f
                                val arcSize = Size(size.width - stroke, size.height - stroke)
                                drawArc(
                                    color = trackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = stroke)
                                )
                                if (progress > 0f) {
                                    drawArc(
                                        color = ringColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f * progress,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = clockText,
                                    style = MaterialTheme.typography.displayMedium.copy(
                                        fontSize = 44.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                val showRound = !runtime.isScout &&
                                    runtime.status != TimerStatus.RESERVING &&
                                    config.breakEnabled &&
                                    ((isIdle && currentIdleMode == TimerMode.POMODORO) || (!isIdle && runtime.mode == TimerMode.POMODORO))
                                if (showRound && (runtime.completedFocusRounds > 0 || !isIdle)) {
                                    val roundInCycle = FocusTimerLogic.displayRoundInCycle(
                                        status = runtime.status,
                                        phase = runtime.phase,
                                        completedFocusRounds = runtime.completedFocusRounds,
                                        pendingBreakPhase = runtime.pendingBreakPhase,
                                        roundsBeforeLongBreak = config.roundsBeforeLongBreak
                                    )
                                    Text(
                                        "第 $roundInCycle / ${config.roundsBeforeLongBreak} 轮",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // 专注链暂停缓冲倒计时提示
                        if (runtime.status == TimerStatus.PAUSED && runtime.track == TimerTrack.CHAIN && !runtime.phase.isBreak) {
                            val timeoutAt = FocusTimerLogic.pauseTimeoutAtMillis(runtime, config)
                            if (timeoutAt != null) {
                                val left = (timeoutAt - nowMillis).coerceAtLeast(0L)
                                Text(
                                    "缓冲剩余 ${FocusTimerLogic.formatClock(left)}（单次 ${config.singlePauseLimitMinutes} 分 · 本轮 ${config.roundPauseLimitMinutes} 分）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        // 操作按钮区
                        when {
                            runtime.status == TimerStatus.RESERVING -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = viewModel::startFromReservation) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("立即开始")
                                    }
                                    OutlinedButton(onClick = viewModel::cancelReservation) {
                                        Text("取消预约")
                                    }
                                }
                            }

                            hasPendingBreak -> {
                                val isLong = runtime.pendingBreakPhase == TimerPhase.LONG_BREAK
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = viewModel::startBreak) {
                                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isLong) "开始长休息" else "开始短休息")
                                        }
                                        OutlinedButton(onClick = viewModel::skipBreak) {
                                            Icon(Icons.Outlined.SkipNext, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("跳过休息")
                                        }
                                    }
                                    TextButton(onClick = {
                                        if (runtime.track == TimerTrack.CHAIN) viewModel.startChainFocus()
                                        else viewModel.startFreeFocus()
                                    }) {
                                        Text("直接继续专注")
                                    }
                                }
                            }

                            isIdle && effectiveTrack == TimerTrack.CHAIN -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        enabled = canStartSelectedChainNode,
                                        onClick = { requestStartFocus(TimerTrack.CHAIN) },
                                        modifier = Modifier
                                            .fillMaxWidth(0.72f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("开始专注")
                                    }
                                    OutlinedButton(
                                        enabled = canStartSelectedChainNode,
                                        onClick = viewModel::startReservation,
                                        modifier = Modifier.fillMaxWidth(0.72f)
                                    ) {
                                        Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("预约 ${config.reservationMinutes} 分钟后")
                                    }
                                    if (!canStartSelectedChainNode) {
                                        Text(
                                            "请先在上方选择末端叶子节点",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = viewModel::startScout) {
                                        Text("${config.scoutMinutes} 分钟侦查")
                                    }
                                }
                            }

                            isIdle -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Button(
                                        onClick = { requestStartFocus(TimerTrack.FREE) },
                                        modifier = Modifier
                                            .fillMaxWidth(0.68f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("开始专注")
                                    }
                                    TextButton(onClick = viewModel::startScout) {
                                        Text("${config.scoutMinutes} 分钟侦查")
                                    }
                                }
                            }

                            runtime.phase.isBreak -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (runtime.status == TimerStatus.RUNNING) {
                                        Button(onClick = viewModel::pauseManual) {
                                            Icon(Icons.Outlined.Pause, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("暂停")
                                        }
                                    } else {
                                        Button(onClick = viewModel::resume) {
                                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("继续")
                                        }
                                    }
                                    OutlinedButton(onClick = viewModel::skipBreak) {
                                        Icon(Icons.Outlined.SkipNext, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("跳过休息")
                                    }
                                }
                            }

                            runtime.status == TimerStatus.PAUSED -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = viewModel::resume) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("继续")
                                    }
                                    OutlinedButton(onClick = viewModel::finishEarly) {
                                        Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("结束")
                                    }
                                }
                            }

                            else -> {
                                // 专注运行中：主界面仅留核心「结束」按钮，暂停与放弃收进右上角 ⋮ 菜单
                                Button(
                                    onClick = viewModel::finishEarly,
                                    modifier = Modifier
                                        .fillMaxWidth(0.6f)
                                        .height(46.dp)
                                ) {
                                    Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("结束")
                                }
                            }
                        }
                    }
                }
            }
            }

            // 专注链计时/暂停/预约时：展示当前叶子步骤清单，支持直接勾选与新增步骤
            if (ui.isChainTimerBusy && runningNode != null && runningNode.isLeaf && !runtime.status.isPendingVerdict) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                runningNode.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FocusChainChecklistSection(
                                node = runningNode,
                                readOnly = false,
                                compact = false,
                                onAddItem = { viewModel.addChecklistItem(runningNode.id, it) },
                                onToggleItem = { viewModel.toggleChecklistItem(runningNode.id, it) },
                                onEditItem = { id, text -> viewModel.updateChecklistItemText(runningNode.id, id, text) },
                                onRemoveItem = { viewModel.removeChecklistItem(runningNode.id, it) },
                                onMarkNodeCompleted = { viewModel.toggleNodeCompleted(runningNode.id) }
                            )
                        }
                    }
                }
            }

            // 快捷配置与设置（空闲时显示）
            if (isSetupVisible) {
                if (effectiveTrack == TimerTrack.FREE || chain != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (effectiveTrack == TimerTrack.FREE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = config.freeMode == TimerMode.POMODORO,
                                        onClick = { viewModel.setFreeMode(TimerMode.POMODORO) },
                                        label = { Text("番茄钟") }
                                    )
                                    FilterChip(
                                        selected = config.freeMode == TimerMode.STOPWATCH,
                                        onClick = { viewModel.setFreeMode(TimerMode.STOPWATCH) },
                                        label = { Text("正计时") }
                                    )
                                }
                                if (config.freeMode == TimerMode.POMODORO) {
                                    Text("专注时长", style = MaterialTheme.typography.titleSmall)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FocusTimerLogic.QUICK_FOCUS_MINUTES.forEach { min ->
                                            FilterChip(
                                                selected = config.focusMinutes == min,
                                                onClick = { viewModel.setFocusMinutes(min) },
                                                label = { Text("$min 分") }
                                            )
                                        }
                                        val isCustom = config.focusMinutes !in FocusTimerLogic.QUICK_FOCUS_MINUTES
                                        FilterChip(
                                            selected = isCustom,
                                            onClick = { showCustomDuration = true },
                                            label = {
                                                Text(if (isCustom) "${config.focusMinutes} 分" else "自定义")
                                            }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        viewModel.refreshLinkableOptions()
                                        showBindDialog = true
                                    },
                                    label = {
                                        Text(
                                            draftTargetLabel,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Outlined.Label, null, Modifier.size(18.dp))
                                    }
                                )
                                AssistChip(
                                    onClick = { showPresetDialog = true },
                                    label = { Text("监控：$linkedPresetName") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.MonitorHeart, null, Modifier.size(18.dp))
                                    }
                                )
                            }

                            if (ui.timetableSessionActive && config.linkedPresetId != null) {
                                Text(
                                    "课表监控中，开启专注不覆盖上课预设。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                }

                // 可折叠计时与监测设置
                item {
                    val cfgSummary = buildList {
                        add(if (config.monitorMode == AppMonitorMode.WHITELIST) "白名单 ${config.whitelistPackages.size}" else "监控黑名单")
                        add("预约 ${config.reservationMinutes} 分")
                        add("暂停 ${config.singlePauseLimitMinutes}/${config.roundPauseLimitMinutes} 分")
                    }.joinToString(" · ")

                    CollapsibleCard(
                        title = "计时与监测设置",
                        expanded = settingsExpanded,
                        onToggle = { settingsExpanded = !settingsExpanded },
                        summary = cfgSummary
                    ) {
                        MinuteStepperRow(
                            label = "侦查时长",
                            value = config.scoutMinutes,
                            unit = "分钟",
                            min = 1,
                            max = 15,
                            onChange = viewModel::setScoutMinutes
                        )
                        MinuteStepperRow(
                            label = "预约倒计时",
                            value = config.reservationMinutes,
                            unit = "分钟",
                            min = 5,
                            max = 30,
                            step = 5,
                            onChange = viewModel::setReservationMinutes
                        )
                        MinuteStepperRow(
                            label = "单次暂停上限",
                            value = config.singlePauseLimitMinutes,
                            unit = "分钟",
                            min = 1,
                            max = 30,
                            onChange = viewModel::setSinglePauseLimit
                        )
                        MinuteStepperRow(
                            label = "整轮暂停上限",
                            value = config.roundPauseLimitMinutes,
                            unit = "分钟",
                            min = config.singlePauseLimitMinutes,
                            max = 60,
                            step = 5,
                            onChange = viewModel::setRoundPauseLimit
                        )
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        SettingSwitchRow(
                            title = "专注链自动暂停",
                            subtitle = "离开允许范围满 15 秒自动暂停并扣除，每次切出提醒",
                            checked = config.chainAutoMonitorEnabled,
                            onCheckedChange = viewModel::setChainAutoMonitor
                        )
                        SettingSwitchRow(
                            title = "每日打卡自动暂停",
                            subtitle = "仅暂停计时并提醒，不触发裁决",
                            checked = config.freeAutoMonitorEnabled,
                            onCheckedChange = viewModel::setFreeAutoMonitor
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = config.monitorMode == AppMonitorMode.WHITELIST,
                                onClick = { viewModel.setMonitorMode(AppMonitorMode.WHITELIST) },
                                label = { Text("独立白名单") }
                            )
                            FilterChip(
                                selected = config.monitorMode == AppMonitorMode.BLACKLIST,
                                onClick = { viewModel.setMonitorMode(AppMonitorMode.BLACKLIST) },
                                label = { Text("复用监控黑名单") }
                            )
                        }
                        if (config.monitorMode == AppMonitorMode.WHITELIST) {
                            OutlinedButton(
                                onClick = { showWhitelistDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("选择允许的应用（已选 ${config.whitelistPackages.size} 个）")
                            }
                        } else if (ui.activeBlacklistCount == 0) {
                            Text(
                                "当前监控预设无启用规则，不会自动暂停。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "监测当前监控预设中的 ${ui.activeBlacklistCount} 个应用（独立于监控总开关，15 秒宽限）。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // 正计时模式隐藏休息相关设置项
                        if (currentIdleMode == TimerMode.POMODORO) {
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            SettingSwitchRow(
                                title = "开启休息阶段",
                                subtitle = "倒计时完成后进入短休，每 ${config.roundsBeforeLongBreak} 轮长休",
                                checked = config.breakEnabled,
                                onCheckedChange = viewModel::setBreakEnabled
                            )
                            if (config.breakEnabled) {
                                MinuteStepperRow(
                                    label = "短休息",
                                    value = config.shortBreakMinutes,
                                    unit = "分钟",
                                    min = 1,
                                    max = 30,
                                    onChange = viewModel::setShortBreakMinutes
                                )
                                MinuteStepperRow(
                                    label = "长休息",
                                    value = config.longBreakMinutes,
                                    unit = "分钟",
                                    min = 5,
                                    max = 60,
                                    step = 5,
                                    onChange = viewModel::setLongBreakMinutes
                                )
                                MinuteStepperRow(
                                    label = "长休息间隔",
                                    value = config.roundsBeforeLongBreak,
                                    unit = "轮",
                                    min = 2,
                                    max = 8,
                                    onChange = viewModel::setRoundsBeforeLongBreak
                                )
                                SettingSwitchRow(
                                    title = "自动衔接下一阶段",
                                    subtitle = "到点后自动开始休息或下一轮专注",
                                    checked = config.autoContinue,
                                    onCheckedChange = viewModel::setAutoContinue
                                )
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        SettingSwitchRow(
                            title = "专注链就位确认",
                            subtitle = "开始专注链前弹出就位提示确认",
                            checked = config.isChainReadyConfirmEnabled,
                            onCheckedChange = viewModel::setChainReadyConfirm
                        )
                        SettingSwitchRow(
                            title = "每日打卡就位确认",
                            subtitle = "开始每日打卡前弹出就位提示确认",
                            checked = config.freeReadyConfirmEnabled,
                            onCheckedChange = viewModel::setFreeReadyConfirm
                        )
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        SettingSwitchRow(
                            title = "计时时屏幕常亮",
                            subtitle = "仅在专注页计时运行中生效",
                            checked = config.keepScreenOn,
                            onCheckedChange = viewModel::setKeepScreenOn
                        )
                    }
                }
            }

            // 今日记录
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "今日记录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showHistoryDialog = true }) {
                        Text("全部历史")
                    }
                }
            }

            if (ui.todaySessions.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "今天还没有专注记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            ui.todaySessions.forEachIndexed { idx, session ->
                                FocusSessionRow(
                                    session = session,
                                    onDelete = { deleteTarget = session }
                                )
                                if (idx < ui.todaySessions.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }

    if (showCustomDuration) {
        DurationPickerDialog(
            title = "自定义专注时长",
            initialMillis = config.focusMinutes * 60_000L,
            quickOptions = listOf(10, 15, 25, 30, 45, 60, 90, 120).map { it * 60_000L },
            maxMillis = 4L * 60L * 60L * 1000L,
            onDismiss = { showCustomDuration = false },
            onConfirm = { millis ->
                viewModel.setFocusMinutes((millis / 60_000L).toInt().coerceIn(1, 240))
                showCustomDuration = false
            }
        )
    }

    if (showBindDialog) {
        FocusBindDialog(
            initialLabel = ui.draftLabel,
            initialLinked = ui.draftLinked,
            recentLabels = ui.recentLabels,
            linkable = ui.linkable,
            onDismiss = { showBindDialog = false },
            onConfirm = { label, linked ->
                viewModel.setDraftSelection(label, linked)
                showBindDialog = false
            }
        )
    }

    if (showPresetDialog) {
        FocusPresetLinkDialog(
            presets = ui.presets,
            selectedPresetId = config.linkedPresetId,
            onDismiss = { showPresetDialog = false },
            onSelect = { presetId ->
                viewModel.setLinkedPreset(presetId)
                showPresetDialog = false
            }
        )
    }

    if (showManualDialog) {
        FocusManualEntryDialog(
            checkinGoals = ui.checkinGoals,
            defaultGoalId = if (config.freeNoCheckin) null else ui.selectedGoalProgress?.goal?.id,
            recentLabels = ui.recentLabels,
            linkable = ui.linkable,
            onDismiss = { showManualDialog = false },
            onSave = { startAt, dur, goalIds, label, linked ->
                viewModel.addManualSession(startAt, dur, goalIds, label, linked)
                showManualDialog = false
            }
        )
    }

    if (showGuideDialog && !runtime.status.isPendingVerdict) {
        FocusGuideDialog(
            scoutMinutes = config.scoutMinutes,
            onDismiss = { showGuideDialog = false }
        )
    }

    if (showHistoryDialog) {
        FocusHistoryDialog(
            sessions = ui.allSessions,
            onDismiss = { showHistoryDialog = false },
            onRequestDelete = { deleteTarget = it }
        )
    }

    if (showPrecedentDialog) {
        FocusPrecedentLibraryDialog(
            precedents = ui.precedents,
            onDismiss = { showPrecedentDialog = false },
            onUpdate = viewModel::updatePrecedent,
            onDelete = viewModel::deletePrecedent
        )
    }

    if (showChainEditor && chain != null) {
        FocusChainEditorDialog(
            chain = chain,
            checkinGoals = ui.checkinGoals,
            onDismiss = { showChainEditor = false },
            onSave = { name, cue, mode, mins, goalIds, strictDiscipline ->
                viewModel.saveChainSettings(name, cue, mode, mins, goalIds, strictDiscipline)
                showChainEditor = false
            }
        )
    }

    if (showWhitelistDialog) {
        FocusWhitelistDialog(
            initialPackages = config.whitelistPackages,
            onDismiss = { showWhitelistDialog = false },
            onConfirm = { pkgs, labels ->
                viewModel.setWhitelist(pkgs, labels)
                showWhitelistDialog = false
            }
        )
    }

    if (showEmptyWhitelistPrompt) {
        AlertDialog(
            onDismissRequest = { showEmptyWhitelistPrompt = false },
            title = { Text("尚未配置允许的应用") },
            text = { Text("白名单为空。除「时账」、桌面和锁屏外，切到其他应用满 15 秒将自动暂停。") },
            confirmButton = {
                TextButton(onClick = {
                    showEmptyWhitelistPrompt = false
                    showWhitelistDialog = true
                }) { Text("去选应用") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showEmptyWhitelistPrompt = false
                    viewModel.markEmptyWhitelistPrompted()
                    requestStartFocus(TimerTrack.CHAIN, skipWhitelistPrompt = true)
                }) { Text("仅息屏专注") }
            }
        )
    }

    if (showGoalDialog) {
        FocusCheckinGoalDialog(
            existing = editingGoal,
            onDismiss = { showGoalDialog = false },
            onSave = { name, mins ->
                viewModel.saveCheckinGoal(editingGoal, name, mins)
                showGoalDialog = false
            },
            onDelete = { id ->
                viewModel.deleteCheckinGoal(id)
                showGoalDialog = false
            }
        )
    }

    if (showFreeAbandonConfirm) {
        AlertDialog(
            onDismissRequest = { showFreeAbandonConfirm = false },
            title = { Text("放弃本次专注？") },
            text = { Text("记录将标为「已放弃」，不计入统计。") },
            confirmButton = {
                TextButton(onClick = {
                    showFreeAbandonConfirm = false
                    viewModel.abandon()
                }) {
                    Text("确认放弃", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFreeAbandonConfirm = false }) { Text("继续专注") }
            }
        )
    }

    if (runtime.status.isPendingVerdict) {
        val isAux = runtime.status == TimerStatus.PENDING_AUX_VERDICT
        val scope = if (isAux) FocusChainPrecedentEntity.SCOPE_AUX else FocusChainPrecedentEntity.SCOPE_MAIN
        val scopedPrecedents = remember(ui.precedents, scope) {
            ui.precedents.filter { it.scope == scope }
        }
        FocusVerdictDialog(
            isAuxScope = isAux,
            trigger = runtime.verdictTrigger,
            detail = runtime.verdictDetail,
            precedents = scopedPrecedents,
            onResolve = viewModel::resolveVerdict
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除专注记录？") },
            text = {
                Text("删除「${target.displayTitle()}」（${formatFocusDurationShort(target.actualDurationMillis)}）后无法恢复。")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSession(target.id)
                    deleteTarget = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    readyConfirmTrack?.let { track ->
        val taskLabel = ui.draftLinked?.title
            ?: ui.draftLabel.takeIf { it.isNotBlank() }
            ?: if (track == TimerTrack.CHAIN) selectedNode?.title else null
        val nextStep = if (track == TimerTrack.CHAIN && selectedNode != null && selectedNode.isLeaf) {
            selectedNode.checklist.firstOrNull { !it.done }?.text
        } else null
        FocusReadyConfirmDialog(
            track = track,
            cue = chain?.cue,
            taskLabel = taskLabel,
            handoffReflection = if (track == TimerTrack.CHAIN) ui.handoffReflection else null,
            nextChecklistStep = nextStep,
            onDismiss = { readyConfirmTrack = null },
            onConfirm = {
                readyConfirmTrack = null
                if (track == TimerTrack.CHAIN) viewModel.startChainFocus()
                else viewModel.startFreeFocus()
            }
        )
    }

    ui.pendingScoutDone?.let { prompt ->
        val scoutNode = prompt.nodeId?.let { ui.chainTree.nodesById[it] } ?: selectedNode
        val canAddChild = prompt.track == TimerTrack.CHAIN && chain != null && scoutNode?.canAddChild == true
        val canAddStep = prompt.track == TimerTrack.CHAIN && chain != null && scoutNode?.isLeaf == true
        FocusScoutDoneDialog(
            prompt = prompt,
            canAddChild = canAddChild,
            canAddStep = canAddStep,
            onAddChild = scoutNode?.takeIf { canAddChild }?.let { target ->
                {
                    viewModel.dismissScoutDone()
                    nodeEditorRequest = NodeEditorRequest.AddChild(target)
                }
            },
            onAddStep = scoutNode?.takeIf { canAddStep }?.let { target ->
                {
                    viewModel.dismissScoutDone()
                    quickStepTargetNodeId = target.id
                }
            },
            onStartFormal = {
                viewModel.dismissScoutDone()
                if (prompt.track == TimerTrack.CHAIN && chain == null) {
                    showCreateChainDialog = true
                } else if (prompt.track == TimerTrack.CHAIN && !canStartSelectedChainNode) {
                    viewModel.startChainFocus()
                } else {
                    requestStartFocus(prompt.track)
                }
            },
            onScoutAgain = {
                viewModel.dismissScoutDone()
                viewModel.startScout()
            },
            onDismiss = viewModel::dismissScoutDone
        )
    }

    ui.pendingReflection?.let { prompt ->
        FocusReflectionDialog(
            prompt = prompt,
            onSave = { reflection, completeCheckIn, completeNode ->
                viewModel.submitReflection(reflection, completeCheckIn, completeNode)
            },
            onSkip = viewModel::dismissReflection
        )
    }

    if (ui.pendingReflection == null) ui.pendingCheckIn?.let { prompt ->
        val kindName = com.example.focusreminder.focustimer.data.FocusLinkedItem.typeLabelFor(prompt.linkedType)
        AlertDialog(
            onDismissRequest = viewModel::dismissCheckIn,
            title = { Text("专注完成") },
            text = { Text("顺手勾选完成$kindName「${prompt.linkedTitle}」？") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmCheckIn) { Text("勾选完成") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCheckIn) { Text("暂不") }
            }
        )
    }

    if (showCreateChainDialog) {
        CreateFocusChainDialog(
            checkinGoals = ui.checkinGoals,
            onDismiss = { showCreateChainDialog = false },
            onCreate = { name, cue, mode, mins, goalIds, strictDiscipline ->
                viewModel.createChain(name, cue, mode, mins, goalIds, strictDiscipline)
                showCreateChainDialog = false
            }
        )
    }

    if (showArchivedChainsDialog) {
        ArchivedChainsDialog(
            archivedChains = ui.archivedChains,
            loadSnapshot = viewModel::loadArchivedChainSnapshot,
            onDismiss = { showArchivedChainsDialog = false },
            onDeleteArchived = viewModel::deleteArchivedChain
        )
    }

    if (showExpandedMindmap && chain != null) {
        ExpandedMindmapDialog(
            chainName = chain.name,
            snapshot = ui.chainTree,
            selectedNodeId = ui.selectedNodeId,
            hideCompleted = config.hideCompletedNodes,
            runningNodeId = runningChainNodeId,
            onToggleHideCompleted = viewModel::setHideCompletedNodes,
            onSelectNode = viewModel::selectNode,
            onAddChild = { nodeEditorRequest = NodeEditorRequest.AddChild(it) },
            onAddSibling = { nodeEditorRequest = NodeEditorRequest.AddSibling(it) },
            onEditNode = { nodeEditorRequest = NodeEditorRequest.Rename(it) },
            onToggleComplete = { viewModel.toggleNodeCompleted(it.id) },
            onDeleteNode = { deleteNodeTarget = it },
            onAddChecklistItem = viewModel::addChecklistItem,
            onToggleChecklistItem = viewModel::toggleChecklistItem,
            onEditChecklistItem = viewModel::updateChecklistItemText,
            onRemoveChecklistItem = viewModel::removeChecklistItem,
            onRequestFinishChain = { finishChainCompleted = true },
            onDismiss = { showExpandedMindmap = false }
        )
    }

    finishChainCompleted?.let { completed ->
        if (chain != null) {
            FinishChainConfirmDialog(
                chainName = chain.name,
                completed = completed,
                leafDone = ui.chainTree.leafDone,
                leafTotal = ui.chainTree.leafTotal,
                totalMillis = ui.chainTree.totalMillis,
                onDismiss = { finishChainCompleted = null },
                onConfirm = {
                    viewModel.archiveActiveChain(completed)
                    finishChainCompleted = null
                    showExpandedMindmap = false
                }
            )
        } else {
            finishChainCompleted = null
        }
    }

    nodeEditorRequest?.let { req ->
        when (req) {
            is NodeEditorRequest.AddChild -> NodeEditorDialog(
                dialogTitle = "新建子节点",
                confirmLabel = "添加",
                showSplitRetainNotice = req.parent.isLeaf && req.parent.hasRetainedDataOnSplit,
                onDismiss = { nodeEditorRequest = null },
                onConfirm = { title ->
                    viewModel.addChildNode(req.parent.id, title)
                    nodeEditorRequest = null
                }
            )
            is NodeEditorRequest.AddSibling -> NodeEditorDialog(
                dialogTitle = "新建同级节点",
                confirmLabel = "添加",
                onDismiss = { nodeEditorRequest = null },
                onConfirm = { title ->
                    viewModel.addSiblingNode(req.sibling.id, title)
                    nodeEditorRequest = null
                }
            )
            is NodeEditorRequest.Rename -> NodeEditorDialog(
                dialogTitle = "编辑节点",
                initialTitle = req.node.title,
                confirmLabel = "保存",
                onDismiss = { nodeEditorRequest = null },
                onConfirm = { title ->
                    viewModel.renameNode(req.node.id, title)
                    nodeEditorRequest = null
                }
            )
        }
    }

    deleteNodeTarget?.let { target ->
        DeleteNodeConfirmDialog(
            nodeTitle = target.title,
            hasChildren = !target.isLeaf,
            onDismiss = { deleteNodeTarget = null },
            onConfirm = {
                viewModel.deleteNode(target.id)
                deleteNodeTarget = null
            }
        )
    }

    quickStepTargetNodeId?.let { nodeId ->
        var stepText by remember(nodeId) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { quickStepTargetNodeId = null },
            title = { Text("添加步骤") },
            text = {
                OutlinedTextField(
                    value = stepText,
                    onValueChange = { stepText = it },
                    label = { Text("步骤内容") },
                    placeholder = { Text("例：整理公式、做 1–5 题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = stepText.trim().isNotEmpty(),
                    onClick = {
                        viewModel.addChecklistItem(nodeId, stepText.trim())
                        quickStepTargetNodeId = null
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { quickStepTargetNodeId = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MinuteStepperRow(
    label: String,
    value: Int,
    unit: String,
    min: Int,
    max: Int,
    step: Int = 1,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(
            enabled = value > min,
            onClick = { onChange((value - step).coerceAtLeast(min)) }
        ) { Text("−") }
        Text(
            "$value $unit",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        TextButton(
            enabled = value < max,
            onClick = { onChange((value + step).coerceAtMost(max)) }
        ) { Text("+") }
    }
}

private sealed interface NodeEditorRequest {
    data class AddChild(val parent: ChainNodeSummary) : NodeEditorRequest
    data class AddSibling(val sibling: ChainNodeSummary) : NodeEditorRequest
    data class Rename(val node: ChainNodeSummary) : NodeEditorRequest
}
