package com.example.focusreminder.focustimer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.focustimer.data.ChainNodeRole
import com.example.focusreminder.focustimer.data.ChainNodeSummary
import com.example.focusreminder.focustimer.data.ChainTreeSnapshot
import com.example.focusreminder.focustimer.data.FocusChainTreeLogic
import com.example.focusreminder.focustimer.data.MindmapLayout
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val MIN_EXPANDED_SCALE = 0.55f
private const val MAX_EXPANDED_SCALE = 1.8f
private const val DOUBLE_TAP_WINDOW_MS = 280L
private const val DOUBLE_TAP_SLOP_PX = 48f

/**
 * 折叠态导图小窗（v2.18.0 搭配 1）：
 * - 固定高度 208dp，与主计时区同处首屏；
 * - 框内消费单指 2D 平移，避免与外层 LazyColumn 冲突；
 * - 双击空白归位，聚焦「当前选中节点（顺带露出父级）」；
 * - 单击节点选中并浮出极简工具条（+ 子节点 / + 同级 / 编辑 / 完成 / 删除）；
 * - 开启「隐藏已完成」且全员完成时保留根节点并叠加柔和引导卡。
 */
@Composable
fun CollapsedMindmapCard(
    snapshot: ChainTreeSnapshot,
    selectedNodeId: Long?,
    hideCompleted: Boolean,
    runningNodeId: Long?,
    onToggleHideCompleted: (Boolean) -> Unit,
    onExpand: () -> Unit,
    onSelectNode: (Long) -> Unit,
    onAddChild: (ChainNodeSummary) -> Unit,
    onAddSibling: (ChainNodeSummary) -> Unit,
    onEditNode: (ChainNodeSummary) -> Unit,
    onToggleComplete: (ChainNodeSummary) -> Unit,
    onDeleteNode: (ChainNodeSummary) -> Unit,
    onRequestFinishChain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val layout = remember(snapshot, hideCompleted) {
        FocusChainTreeLogic.computeLayout(snapshot, hideCompleted)
    }
    var showToolbarForId by remember(snapshot.rootId) { mutableStateOf<Long?>(null) }
    var recenterTrigger by remember { mutableLongStateOf(0L) }
    val selectedNode = selectedNodeId?.let { snapshot.nodesById[it] } ?: snapshot.root

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(208.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clipToBounds()
            ) {
                val density = LocalDensity.current
                val viewportW = with(density) { maxWidth.toPx() }
                val viewportH = with(density) { maxHeight.toPx() }

                var panX by remember(snapshot.rootId) { mutableFloatStateOf(0f) }
                var panY by remember(snapshot.rootId) { mutableFloatStateOf(0f) }

                fun focusTarget(targetId: Long?) {
                    val offset = computeFocusOffsetPx(
                        layout = layout,
                        snapshot = snapshot,
                        targetId = targetId,
                        viewportW = viewportW,
                        viewportH = viewportH,
                        scale = 1f,
                        densityPx = density.density
                    )
                    panX = offset.x
                    panY = offset.y
                }

                LaunchedEffect(snapshot.rootId, selectedNodeId, layout.nodes.size, recenterTrigger, viewportW, viewportH) {
                    if (viewportW > 0f && viewportH > 0f) {
                        focusTarget(selectedNodeId ?: snapshot.rootId)
                    }
                }

                var lastTapTime by remember { mutableLongStateOf(0L) }
                var lastTapPos by remember { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(layout, viewportW, viewportH, selectedNodeId) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPos = down.position
                                var moved = false
                                var prevPos = startPos
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    if (!change.pressed) break
                                    val delta = change.position - prevPos
                                    if (!moved && (change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                    }
                                    if (moved && change.positionChanged()) {
                                        panX += delta.x
                                        panY += delta.y
                                        change.consume()
                                    }
                                    prevPos = change.position
                                }
                                if (!moved && !down.isConsumed) {
                                    val now = System.currentTimeMillis()
                                    val isDouble = (now - lastTapTime) <= DOUBLE_TAP_WINDOW_MS &&
                                        (startPos - lastTapPos).getDistance() <= DOUBLE_TAP_SLOP_PX
                                    if (isDouble) {
                                        showToolbarForId = null
                                        recenterTrigger++
                                        lastTapTime = 0L
                                    } else {
                                        showToolbarForId = null
                                        lastTapTime = now
                                        lastTapPos = startPos
                                    }
                                }
                            }
                        }
                ) {
                    MindmapCanvasContent(
                        snapshot = snapshot,
                        layout = layout,
                        selectedNodeId = selectedNodeId,
                        runningNodeId = runningNodeId,
                        panX = panX,
                        panY = panY,
                        scale = 1f,
                        onNodeClick = { node ->
                            onSelectNode(node.id)
                            showToolbarForId = if (showToolbarForId == node.id) null else node.id
                        }
                    )
                }

                // 右上角快捷控制条：隐藏已完成 / 归位 / 全屏展开
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onToggleHideCompleted(!hideCompleted) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (hideCompleted) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (hideCompleted) "显示已完成节点" else "隐藏已完成节点",
                            tint = if (hideCompleted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { recenterTrigger++ },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CenterFocusStrong,
                            contentDescription = "归位当前节点",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = "全屏展开导图",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 左下角极简提示
                if (!layout.allHiddenExceptRoot) {
                    Text(
                        text = "拖动视角 · 双击归位",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                // 全员完成且隐藏时：保留根节点并叠加柔和引导卡防空屏
                if (layout.allHiddenExceptRoot) {
                    AllCompletedGuideOverlay(
                        onShowCompleted = { onToggleHideCompleted(false) },
                        onFinishChain = onRequestFinishChain,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                    )
                }
            }
        }

        // 单击节点浮出的极简操作条
        val toolbarNode = showToolbarForId?.let { snapshot.nodesById[it] }
        if (toolbarNode != null && selectedNode != null && toolbarNode.id == selectedNode.id) {
            NodeQuickActionBar(
                node = toolbarNode,
                canDelete = !toolbarNode.isRoot,
                onAddChild = { onAddChild(toolbarNode) },
                onAddSibling = { onAddSibling(toolbarNode) },
                onEdit = { onEditNode(toolbarNode) },
                onToggleComplete = { onToggleComplete(toolbarNode) },
                onDelete = {
                    showToolbarForId = null
                    onDeleteNode(toolbarNode)
                },
                onClose = { showToolbarForId = null }
            )
        }
    }
}

/**
 * 展开态全屏导图画布（v2.18.0 搭配 1）：
 * - 单指平移 + 双指质心缩放（0.55x–1.8x，手算质心与间距以兼容当前 Compose 版本）；
 * - 顶栏：进度、「隐藏已完成」开关（与折叠态同步）与「全景适应」按钮；
 * - 底部：悬浮详情条（叶子展示耗时与内嵌步骤清单，分支展示汇总与拆分前保留的只读清单）。
 */
@Composable
fun ExpandedMindmapDialog(
    chainName: String,
    snapshot: ChainTreeSnapshot,
    selectedNodeId: Long?,
    hideCompleted: Boolean,
    runningNodeId: Long?,
    onToggleHideCompleted: (Boolean) -> Unit,
    onSelectNode: (Long) -> Unit,
    onAddChild: (ChainNodeSummary) -> Unit,
    onAddSibling: (ChainNodeSummary) -> Unit,
    onEditNode: (ChainNodeSummary) -> Unit,
    onToggleComplete: (ChainNodeSummary) -> Unit,
    onDeleteNode: (ChainNodeSummary) -> Unit,
    onAddChecklistItem: (nodeId: Long, text: String) -> Unit,
    onToggleChecklistItem: (nodeId: Long, itemId: String) -> Unit,
    onEditChecklistItem: (nodeId: Long, itemId: String, newText: String) -> Unit,
    onRemoveChecklistItem: (nodeId: Long, itemId: String) -> Unit,
    onRequestFinishChain: () -> Unit,
    onDismiss: () -> Unit
) {
    val layout = remember(snapshot, hideCompleted) {
        FocusChainTreeLogic.computeLayout(snapshot, hideCompleted)
    }
    val selectedNode = selectedNodeId?.let { snapshot.nodesById[it] } ?: snapshot.root
    var fitTrigger by remember { mutableLongStateOf(0L) }
    var detailExpanded by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭全屏导图")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chainName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${snapshot.leafDone}/${snapshot.leafTotal} 节 · ${formatFocusDurationShort(snapshot.totalMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onToggleHideCompleted(!hideCompleted) }) {
                        Icon(
                            imageVector = if (hideCompleted) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (hideCompleted) "显示已完成节点" else "隐藏已完成节点",
                            tint = if (hideCompleted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(onClick = { fitTrigger++ }) {
                        Icon(
                            imageVector = Icons.Outlined.FitScreen,
                            contentDescription = "全景适应",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // 画布主区
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .clipToBounds()
                ) {
                    val density = LocalDensity.current
                    val viewportW = with(density) { maxWidth.toPx() }
                    val viewportH = with(density) { maxHeight.toPx() }

                    var panX by remember(snapshot.rootId) { mutableFloatStateOf(0f) }
                    var panY by remember(snapshot.rootId) { mutableFloatStateOf(0f) }
                    var scale by remember(snapshot.rootId) { mutableFloatStateOf(1f) }

                    LaunchedEffect(snapshot.rootId, layout.nodes.size, fitTrigger, viewportW, viewportH) {
                        if (viewportW > 0f && viewportH > 0f) {
                            val (s, off) = computeFitTransformPx(layout, viewportW, viewportH, density.density)
                            scale = s
                            panX = off.x
                            panY = off.y
                        }
                    }

                    var lastTapTime by remember { mutableLongStateOf(0L) }
                    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(layout, viewportW, viewportH) {
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val startPos = firstDown.position
                                    var moved = false
                                    var hadMultiTouch = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            hadMultiTouch = true
                                            moved = true
                                            val p0 = pressed[0].position
                                            val p1 = pressed[1].position
                                            val pp0 = pressed[0].previousPosition
                                            val pp1 = pressed[1].previousPosition
                                            val currC = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)
                                            val prevC = Offset((pp0.x + pp1.x) / 2f, (pp0.y + pp1.y) / 2f)
                                            val currSpan = hypot(p1.x - p0.x, p1.y - p0.y)
                                            val prevSpan = hypot(pp1.x - pp0.x, pp1.y - pp0.y)
                                            if (prevSpan > 1f && currSpan > 1f) {
                                                val targetScale = (scale * (currSpan / prevSpan))
                                                    .coerceIn(MIN_EXPANDED_SCALE, MAX_EXPANDED_SCALE)
                                                val zoom = targetScale / scale
                                                panX = currC.x - (prevC.x - panX) * zoom
                                                panY = currC.y - (prevC.y - panY) * zoom
                                                scale = targetScale
                                            }
                                            pressed.forEach { if (it.positionChanged()) it.consume() }
                                        } else if (!hadMultiTouch) {
                                            val c = pressed[0]
                                            val delta = c.position - c.previousPosition
                                            if (!moved && (c.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                                moved = true
                                            }
                                            if (moved && c.positionChanged()) {
                                                panX += delta.x
                                                panY += delta.y
                                                c.consume()
                                            }
                                        }
                                    }
                                    if (!moved && !hadMultiTouch && !firstDown.isConsumed) {
                                        val now = System.currentTimeMillis()
                                        if ((now - lastTapTime) <= DOUBLE_TAP_WINDOW_MS &&
                                            (startPos - lastTapPos).getDistance() <= DOUBLE_TAP_SLOP_PX
                                        ) {
                                            fitTrigger++
                                            lastTapTime = 0L
                                        } else {
                                            lastTapTime = now
                                            lastTapPos = startPos
                                        }
                                    }
                                }
                            }
                    ) {
                        MindmapCanvasContent(
                            snapshot = snapshot,
                            layout = layout,
                            selectedNodeId = selectedNodeId,
                            runningNodeId = runningNodeId,
                            panX = panX,
                            panY = panY,
                            scale = scale,
                            onNodeClick = { node ->
                                onSelectNode(node.id)
                                detailExpanded = true
                            }
                        )
                    }

                    if (layout.allHiddenExceptRoot) {
                        AllCompletedGuideOverlay(
                            onShowCompleted = { onToggleHideCompleted(false) },
                            onFinishChain = onRequestFinishChain,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                        )
                    }
                }

                // 底部悬浮详情条（选中节点操作 + 叶子内嵌清单 / 分支保留清单）
                if (selectedNode != null) {
                    Surface(
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { detailExpanded = !detailExpanded },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedNode.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildString {
                                        append(
                                            when (selectedNode.role) {
                                                ChainNodeRole.ROOT -> "根节点"
                                                ChainNodeRole.BRANCH -> "分支 · ${selectedNode.leafDone}/${selectedNode.leafTotal} 节"
                                                ChainNodeRole.LEAF -> if (selectedNode.isCompleted) "已完成" else "待完成"
                                            }
                                        )
                                        append(" · ")
                                        append(formatFocusDurationShort(selectedNode.totalMillis))
                                        if (!selectedNode.isLeaf && selectedNode.ownMillis > 0L) {
                                            append("（含拆前 ${formatFocusDurationShort(selectedNode.ownMillis)}）")
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { detailExpanded = !detailExpanded }) {
                                    Text(if (detailExpanded) "收起" else "展开")
                                }
                            }

                            NodeQuickActionBar(
                                node = selectedNode,
                                canDelete = !selectedNode.isRoot,
                                onAddChild = { onAddChild(selectedNode) },
                                onAddSibling = { onAddSibling(selectedNode) },
                                onEdit = { onEditNode(selectedNode) },
                                onToggleComplete = { onToggleComplete(selectedNode) },
                                onDelete = { onDeleteNode(selectedNode) },
                                onClose = null
                            )

                            if (detailExpanded && (selectedNode.isLeaf || selectedNode.checklist.isNotEmpty())) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    FocusChainChecklistSection(
                                        node = selectedNode,
                                        readOnly = !selectedNode.isLeaf,
                                        compact = false,
                                        onAddItem = { onAddChecklistItem(selectedNode.id, it) },
                                        onToggleItem = { onToggleChecklistItem(selectedNode.id, it) },
                                        onEditItem = { id, text -> onEditChecklistItem(selectedNode.id, id, text) },
                                        onRemoveItem = { onRemoveChecklistItem(selectedNode.id, it) },
                                        onMarkNodeCompleted = { onToggleComplete(selectedNode) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MindmapCanvasContent(
    snapshot: ChainTreeSnapshot,
    layout: MindmapLayout,
    selectedNodeId: Long?,
    runningNodeId: Long?,
    panX: Float,
    panY: Float,
    scale: Float,
    onNodeClick: (ChainNodeSummary) -> Unit
) {
    val density = LocalDensity.current
    val edgeNormalColor = MaterialTheme.colorScheme.outlineVariant
    val edgeDoneColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)

    Box(
        modifier = Modifier
            .size(
                width = layout.contentWidthDp.coerceAtLeast(1f).dp,
                height = layout.contentHeightDp.coerceAtLeast(1f).dp
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = panX
                translationY = panY
                scaleX = scale
                scaleY = scale
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 1.6.dp.toPx()
            layout.edges.forEach { edge ->
                val sx = edge.startXDp.dp.toPx()
                val sy = edge.startYDp.dp.toPx()
                val ex = edge.endXDp.dp.toPx()
                val ey = edge.endYDp.dp.toPx()
                val midX = (sx + ex) / 2f
                val path = Path().apply {
                    moveTo(sx, sy)
                    cubicTo(midX, sy, midX, ey, ex, ey)
                }
                drawPath(
                    path = path,
                    color = if (edge.completed) edgeDoneColor else edgeNormalColor,
                    style = Stroke(width = strokePx)
                )
            }
        }

        layout.nodes.forEach { nl ->
            val node = snapshot.nodesById[nl.nodeId] ?: return@forEach
            val isSelected = nl.nodeId == selectedNodeId
            val isRunning = nl.nodeId == runningNodeId
            val xPx = with(density) { nl.xDp.dp.toPx().roundToInt() }
            val yPx = with(density) { nl.yDp.dp.toPx().roundToInt() }
            MindmapNodeCard(
                node = node,
                selected = isSelected,
                running = isRunning,
                onClick = { onNodeClick(node) },
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .size(width = nl.widthDp.dp, height = nl.heightDp.dp)
            )
        }
    }
}

@Composable
private fun MindmapNodeCard(
    node: ChainNodeSummary,
    selected: Boolean,
    running: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        running -> MaterialTheme.colorScheme.primaryContainer
        node.role == ChainNodeRole.ROOT -> MaterialTheme.colorScheme.secondaryContainer
        node.isCompleted -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        node.role == ChainNodeRole.BRANCH -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        selected || running -> MaterialTheme.colorScheme.primary
        node.isCompleted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val borderWidth = if (selected || running) 1.8.dp else 1.dp
    val shape = RoundedCornerShape(if (node.role == ChainNodeRole.ROOT) 14.dp else 12.dp)

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (node.isCompleted) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "已完成",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = node.title,
                style = if (node.role == ChainNodeRole.ROOT) {
                    MaterialTheme.typography.labelLarge
                } else {
                    MaterialTheme.typography.labelMedium
                },
                fontWeight = if (node.role == ChainNodeRole.ROOT || selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (node.isCompleted && !running) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                textDecoration = if (node.isCompleted && node.isLeaf && !node.isRoot) {
                    TextDecoration.LineThrough
                } else {
                    TextDecoration.None
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(2.dp))
        val meta = buildString {
            if (running) {
                append("进行中")
            } else if (!node.isLeaf) {
                append("${node.leafDone}/${node.leafTotal}")
            } else if (node.checklistTotal > 0) {
                append("${node.checklistDone}/${node.checklistTotal}")
            } else {
                append(if (node.isRoot) "根节点" else "叶子")
            }
            if (node.totalMillis > 0L) {
                append(" · ")
                append(formatFocusDurationShort(node.totalMillis))
            }
        }
        Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NodeQuickActionBar(
    node: ChainNodeSummary,
    canDelete: Boolean,
    onAddChild: () -> Unit,
    onAddSibling: () -> Unit,
    onEdit: () -> Unit,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
    onClose: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (node.canAddChild) {
                TextButton(onClick = onAddChild) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("子节点", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (!node.isRoot) {
                TextButton(onClick = onAddSibling) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("同级", style = MaterialTheme.typography.labelMedium)
                }
            }
            TextButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(2.dp))
                Text("编辑", style = MaterialTheme.typography.labelMedium)
            }
            if (node.isLeaf) {
                TextButton(onClick = onToggleComplete) {
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(
                        if (node.isCompleted) "撤销完成" else "完成",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            if (canDelete) {
                TextButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "删除",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "收起工具条", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun AllCompletedGuideOverlay(
    onShowCompleted: () -> Unit,
    onFinishChain: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "全部节点已完成",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onShowCompleted) {
                    Text("显示已完成")
                }
                Button(onClick = onFinishChain) {
                    Text("结链完成")
                }
            }
        }
    }
}

/** 计算将目标节点（若存在父节点则顺带偏向露出父级）置于视口舒适区的平移量。 */
private fun computeFocusOffsetPx(
    layout: MindmapLayout,
    snapshot: ChainTreeSnapshot,
    targetId: Long?,
    viewportW: Float,
    viewportH: Float,
    scale: Float,
    densityPx: Float
): Offset {
    val nodeLayout = targetId?.let { layout.nodesById[it] } ?: layout.nodes.firstOrNull() ?: return Offset.Zero
    val hasParent = targetId?.let { snapshot.nodesById[it]?.parentId != null } == true
    val anchorXRatio = if (hasParent) 0.62f else 0.5f
    val targetX = nodeLayout.centerXDp * densityPx * scale
    val targetY = nodeLayout.centerYDp * densityPx * scale
    return Offset(
        x = viewportW * anchorXRatio - targetX,
        y = viewportH * 0.5f - targetY
    )
}

/** 计算全屏态「全景适应」的缩放与居中平移。 */
private fun computeFitTransformPx(
    layout: MindmapLayout,
    viewportW: Float,
    viewportH: Float,
    densityPx: Float
): Pair<Float, Offset> {
    val contentW = (layout.contentWidthDp * densityPx).coerceAtLeast(1f)
    val contentH = (layout.contentHeightDp * densityPx).coerceAtLeast(1f)
    val pad = 24f * densityPx
    val availW = (viewportW - pad).coerceAtLeast(1f)
    val availH = (viewportH - pad).coerceAtLeast(1f)
    val fitScale = minOf(availW / contentW, availH / contentH, 1.0f)
        .coerceIn(MIN_EXPANDED_SCALE, MAX_EXPANDED_SCALE)
    val offX = (viewportW - contentW * fitScale) / 2f
    val offY = (viewportH - contentH * fitScale) / 2f
    return fitScale to Offset(offX, offY)
}
