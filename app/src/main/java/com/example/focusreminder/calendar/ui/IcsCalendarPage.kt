package com.example.focusreminder.calendar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.calendar.data.IcsEngine
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.IcsEventEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.TodoEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

// ── 课程表视觉常量 ──────────────────────────────────────────────────────
private const val MINUTES_PER_ROW = 30
private val ROW_HEIGHT = 28.dp
private val GUTTER_WIDTH = 42.dp
/** 色块与格子边缘的留缝：块之间出现明显间隙，借鉴课程表类 App 的疏朗排版。 */
private val BLOCK_GAP = 2.dp
private val GRID_LINE = Color(0xFFEAEAEA)
private val ICS_BLUE = Color(0xFF1E88E5)
private val OWN_EVENT_GREEN = Color(0xFF43A047)
private val OWN_TODO_ORANGE = Color(0xFFFB8C00)
private val OWN_TASK_PURPLE = Color(0xFF8E24AA)
private val OWN_REMINDER_TEAL = Color(0xFF00897B)
private val CONFLICT_RED = Color(0xFFE53935)

/** 周课程表上的一个色块（Outlook 事件或自建事项），时间已按日裁剪。 */
data class TimetableBlock(
    val dayIndex: Int,      // 0=周一 … 6=周日
    val startMinute: Int,   // 当日分钟
    val endMinute: Int,
    val title: String,
    val location: String? = null,
    val color: Color,
    val isIcs: Boolean,
    val transparent: Boolean = false,
    val conflicts: Boolean = false,
    val lane: Int = 0,
    val lanes: Int = 1,
    /** 事项来源标签（日程/截止/待办/提醒/Outlook），详情弹窗显示用。 */
    val typeLabel: String = "事项",
    /** ICS 事件主键：课程详情弹窗里改强提醒设置用（v2.9.14）；非 ICS 为 null。 */
    val eventId: Long? = null
)

/**
 * 日历第二页：Outlook（.ics）日历。顶部月网格与第一页共享选中日期，
 * 下方 WakeUp 课程表风格周时间表（7 列 × 30 分钟行），叠加自建事项，
 * 与 Outlook 忙块重叠的块标红（冲突可视化）。
 */
@Composable
fun IcsCalendarPage(
    viewModel: CalendarViewModel,
    state: CalendarUiState
) {
    val icsEvents by viewModel.icsEvents.collectAsStateWithLifecycle()
    val importing by viewModel.icsImporting.collectAsStateWithLifecycle()
    val message by viewModel.icsMessage.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val lastImport = remember { viewModel.icsLastImportLabel() }

    val pickIcs = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importIcs) }

    Column(Modifier.fillMaxSize()) {
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Outlook 日历", style = MaterialTheme.typography.titleSmall)
                        Text(
                            when {
                                importing -> "正在导入…"
                                icsEvents.isEmpty() -> "尚未导入 · 支持 Outlook 导出的 .ics 文件"
                                else -> "${icsEvents.size} 个事件" +
                                    (lastImport?.let { " · 上次导入：$it" } ?: "")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        enabled = !importing,
                        onClick = {
                            // 不按 MIME 过滤：QQ/微信下载的 .ics 常无标准类型，
                            // 过滤会使其不可选；导入时解析失败会给出错误提示。
                            pickIcs.launch(arrayOf("*/*"))
                        }
                    ) { Text("导入 .ics") }
                    if (icsEvents.isNotEmpty()) {
                        TextButton(
                            enabled = !importing,
                            onClick = { showClearConfirm = true }
                        ) { Text("清空") }
                    }
                }
                message?.let { msg ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::dismissIcsMessage) { Text("知道了") }
                    }
                }
            }
        }

        if (icsEvents.isEmpty() && !importing) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(24.dp)) {
                    Text("还没有导入 Outlook 日历", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "在 Outlook 网页版选择「日历 → 导出」下载 .ics 文件，" +
                            "然后点上方「导入 .ics」。导入后这里按周显示忙/闲时间表，" +
                            "新建日程/提醒/待办时也会提示与 Outlook 事件的冲突。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        } else {
            MonthHeader(
                monthLabel = "${state.month.year} 年 ${state.month.monthValue} 月",
                expanded = expanded,
                onToggle = { expanded = !expanded },
                onPrev = { viewModel.changeMonth(-1) },
                onNext = { viewModel.changeMonth(1) },
                onToday = viewModel::goToday
            )
            WeekdayHeader()
            val icsDates by produceState(emptySet<LocalDate>(), icsEvents, state.month) {
                val zone = ZoneId.systemDefault()
                val start = state.month.atDay(1).minusDays(7)
                    .atStartOfDay(zone).toInstant().toEpochMilli()
                val end = state.month.plusMonths(1).atDay(1).plusDays(7)
                    .atStartOfDay(zone).toInstant().toEpochMilli()
                value = runCatching { viewModel.icsDatesInRange(start, end) }
                    .getOrDefault(emptySet())
            }
            MonthGrid(
                state = state,
                viewModel = viewModel,
                expanded = expanded,
                onSelect = viewModel::selectDate,
                icsDates = icsDates
            )
            HorizontalDivider(Modifier.padding(top = 8.dp))
            WeekTimetable(
                viewModel = viewModel,
                state = state,
                icsEvents = icsEvents
            )
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空 Outlook 日历？") },
            text = { Text("已导入的 Outlook 事件将被删除，可随时重新导入。自建日程不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    viewModel.clearIcs()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}

// ── 周课程表 ────────────────────────────────────────────────────────────

/** 行高缩放范围：0.5×（16 分钟视图更紧凑）～ 2.5×（单格更大更好点）。 */
private const val ROW_SCALE_MIN = 0.5f
private const val ROW_SCALE_MAX = 2.5f

@Composable
private fun WeekTimetable(
    viewModel: CalendarViewModel,
    state: CalendarUiState,
    icsEvents: List<IcsEventEntity>
) {
    val zone = remember { ZoneId.systemDefault() }
    val weekStart = state.selectedDate
        .minusDays((state.selectedDate.dayOfWeek.value - 1).toLong())
    val startMillis = weekStart.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMillis = weekStart.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()

    var icsOccurrences by remember {
        mutableStateOf<List<IcsEngine.IcsOccurrence>>(emptyList())
    }
    LaunchedEffect(icsEvents, weekStart) {
        icsOccurrences = runCatching {
            viewModel.icsOccurrencesBetween(startMillis, endMillis)
        }.getOrDefault(emptyList())
    }

    val activeTodos by viewModel.activeTodos.collectAsStateWithLifecycle()
    val ownRaw = remember(state.events, state.tasks, activeTodos, state.reminders, weekStart) {
        buildOwnBlocks(state.events, state.tasks, activeTodos, state.reminders, weekStart, zone)
    }
    val icsRaw = remember(icsOccurrences, weekStart) {
        buildIcsBlocks(icsOccurrences, weekStart, zone)
    }
    // 冲突标记：忙的 Outlook 块与自建块按分钟区间重叠即互标红色。
    val marked = remember(icsRaw, ownRaw) {
        fun overlaps(a: TimetableBlock, b: TimetableBlock) =
            a.dayIndex == b.dayIndex && a.startMinute < b.endMinute && b.startMinute < a.endMinute
        val icsMarked = icsRaw.map { block ->
            if (block.transparent) block
            else block.copy(conflicts = ownRaw.any { overlaps(block, it) })
        }
        val ownMarked = ownRaw.map { block ->
            block.copy(
                conflicts = icsRaw.any { !it.transparent && overlaps(block, it) }
            )
        }
        icsMarked to ownMarked
    }
    val (icsBlocks, ownBlocks) = marked
    // 全天块只在顶部条显示，不进时间网格。
    val allDayChips = remember(icsBlocks, ownBlocks) {
        (icsBlocks + ownBlocks)
            .filter { it.startMinute == 0 && it.endMinute >= 1440 }
            .groupBy({ it.dayIndex }, { it })
    }
    val allBlocks = remember(icsBlocks, ownBlocks) {
        withLanes((icsBlocks + ownBlocks).filter { !(it.startMinute == 0 && it.endMinute >= 1440) })
    }

    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    // 点中的色块：非空时弹出详情窗口（最上层），点窗口外任意位置关闭。
    var selectedBlock by remember { mutableStateOf<TimetableBlock?>(null) }
    // 双指捏合缩放行高；双击恢复默认。
    var rowScale by rememberSaveable { mutableStateOf(1f) }
    val rowHeight = ROW_HEIGHT * rowScale
    val totalHeight = rowHeight * (24 * 60 / MINUTES_PER_ROW)
    LaunchedEffect(weekStart) {
        // 默认滚到 7:00
        scroll.scrollTo(with(density) { (7 * 60 / MINUTES_PER_ROW) * ROW_HEIGHT.roundToPx() })
    }

    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        // 星期 + 日期表头
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(GUTTER_WIDTH))
            (0..6).forEach { d ->
                val date = weekStart.plusDays(d.toLong())
                val selected = date == state.selectedDate
                Box(
                    Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${CalendarViewModel.weekdayShort(date.dayOfWeek.value)} ${date.dayOfMonth}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        // 全天事件条
        Row(Modifier.fillMaxWidth().heightIn(min = 20.dp)) {
            Spacer(Modifier.width(GUTTER_WIDTH))
            (0..6).forEach { d ->
                Box(Modifier.weight(1f).padding(horizontal = 1.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        allDayChips[d]?.take(2)?.forEach { chip ->
                            Text(
                                chip.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = Color.White,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(chip.color.copy(alpha = 0.85f))
                                    .padding(horizontal = 2.dp)
                            )
                        }
                        val more = (allDayChips[d]?.size ?: 0) - 2
                        if (more > 0) {
                            Text(
                                "+$more",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        // 滚动时间表：单指滚动，双指捏合缩放行高，双击恢复默认。
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { rowScale = 1f })
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val oldScale = rowScale
                                rowScale = (oldScale * event.calculateZoom())
                                    .coerceIn(ROW_SCALE_MIN, ROW_SCALE_MAX)
                                val actualZoom = rowScale / oldScale
                                if (actualZoom != 1f) {
                                    // 以双指中心为焦点：缩放前后焦点下的内容点保持原位。
                                    val focalY = event.changes
                                        .map { it.position.y }
                                        .average()
                                        .toFloat()
                                    val target = (scroll.value + focalY) * actualZoom - focalY
                                    scroll.dispatchRawDelta(target - scroll.value)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .verticalScroll(scroll)
        ) {
            Box(Modifier.width(GUTTER_WIDTH).height(totalHeight)) {
                (0..23).forEach { h ->
                    Text(
                        "$h",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(y = rowHeight * (h * 2f) + 2.dp)
                    )
                }
            }
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .height(totalHeight)
            ) {
                val dayWidth = maxWidth / 7
                Canvas(Modifier.fillMaxSize()) {
                    val rowPx = rowHeight.toPx()
                    val dayPx = size.width / 7f
                    (0..7).forEach { d ->
                        drawLine(
                            GRID_LINE,
                            Offset(dayPx * d, 0f),
                            Offset(dayPx * d, size.height),
                            strokeWidth = 1f
                        )
                    }
                    (0..(24 * 60 / MINUTES_PER_ROW)).forEach { r ->
                        val y = rowPx * r
                        drawLine(
                            GRID_LINE,
                            Offset(0f, y),
                            Offset(size.width, y),
                            strokeWidth = if (r % 2 == 0) 1.4f else 0.8f
                        )
                    }
                }
                allBlocks.forEach { block ->
                    TimetableBlockBox(block, dayWidth, rowHeight) { selectedBlock = block }
                }
            }
        }
        selectedBlock?.let { block ->
            BlockDetailPopup(
                block = block,
                date = weekStart.plusDays(block.dayIndex.toLong()),
                event = block.eventId?.let { id -> icsEvents.firstOrNull { it.id == id } },
                onSaveStrong = { eventId, enabled, colorHex ->
                    scope.launch {
                        runCatching { viewModel.setIcsStrongReminder(eventId, enabled, colorHex) }
                    }
                },
                onDismiss = { selectedBlock = null }
            )
        }
    }
}

@Composable
private fun TimetableBlockBox(
    block: TimetableBlock,
    dayWidth: Dp,
    rowHeight: Dp,
    onClick: () -> Unit
) {
    val lanes = block.lanes.coerceAtLeast(1)
    val laneWidth = dayWidth / lanes
    val height = (rowHeight * ((block.endMinute - block.startMinute) / MINUTES_PER_ROW.toFloat()) - BLOCK_GAP * 2)
        .coerceAtLeast(12.dp)
    Box(
        Modifier
            .offset(
                x = dayWidth * block.dayIndex + laneWidth * block.lane + BLOCK_GAP,
                y = rowHeight * (block.startMinute / MINUTES_PER_ROW.toFloat()) + BLOCK_GAP
            )
            .width(laneWidth - BLOCK_GAP * 2)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    block.conflicts -> CONFLICT_RED.copy(alpha = 0.30f)
                    block.transparent -> ICS_BLUE.copy(alpha = 0.20f)
                    else -> block.color.copy(alpha = 0.88f)
                }
            )
            .then(
                if (block.conflicts) {
                    Modifier.border(1.5.dp, CONFLICT_RED, RoundedCornerShape(6.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp)
    ) {
        // 两段式：标题在上，地点「@…」在下（小一号、半透明），借鉴课程表类 App 排版。
        // 不限行数、超出裁剪：窄格内自动逐字竖排，捏合放大后可读全名；字号固定不随缩放。
        Column {
            Text(
                block.title,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = if (block.conflicts) CONFLICT_RED else Color.White,
                overflow = TextOverflow.Clip
            )
            block.location?.takeIf { it.isNotBlank() }?.let { loc ->
                Text(
                    "@$loc",
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Clip,
                    color = if (block.conflicts) CONFLICT_RED else Color.White.copy(alpha = 0.75f)
                )
            }
        }
    }
}

// ── 块构建 ──────────────────────────────────────────────────────────────

private fun fmtMinute(m: Int): String = "%02d:%02d".format(m / 60, m % 60)

/**
 * 色块详情独立窗口（Popup，系统窗口层悬浮于最上层）。
 * focusable + dismissOnClickOutside：点窗口外任意位置或按返回键即关闭。
 */
@Composable
private fun BlockDetailPopup(
    block: TimetableBlock,
    date: LocalDate,
    event: IcsEventEntity?,
    onSaveStrong: (Long, Boolean, String?) -> Unit,
    onDismiss: () -> Unit
) {
    Popup(
        alignment = Alignment.Center,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true)
    ) {
        Card(Modifier.fillMaxWidth(0.82f)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "●",
                        color = if (block.conflicts) CONFLICT_RED else block.color,
                        fontSize = 10.sp
                    )
                    Text(
                        block.typeLabel + if (block.transparent) " · 闲" else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                Text(
                    block.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(
                    "${date.monthValue}/${date.dayOfMonth} " +
                        "${CalendarViewModel.weekdayShort(date.dayOfWeek.value)} " +
                        "${fmtMinute(block.startMinute)}–${fmtMinute(block.endMinute)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
                block.location?.takeIf { it.isNotBlank() }?.let { loc ->
                    Text(
                        "地点：$loc",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (block.conflicts) {
                    Text(
                        "⚠ 与 Outlook 事件/自建事项时间冲突",
                        style = MaterialTheme.typography.bodySmall,
                        color = CONFLICT_RED,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                // v2.9.14 强提醒：课程详情内直接开关+选色（到点弹大卡并语音播报）
                if (event != null) {
                    var strongEnabled by remember(event.id) {
                        mutableStateOf(event.strongReminderEnabled)
                    }
                    var strongColor by remember(event.id) {
                        mutableStateOf(event.strongReminderColor)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("强提醒", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "上课前弹大卡并语音播报",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = strongEnabled,
                            onCheckedChange = { checked ->
                                strongEnabled = checked
                                onSaveStrong(event.id, checked, strongColor)
                            }
                        )
                    }
                    if (strongEnabled) {
                        com.example.focusreminder.core.strongreminder.StrongColorPaletteRow(
                            label = "卡片底色",
                            selectedHex = strongColor,
                            onSelect = { hex ->
                                strongColor = hex
                                onSaveStrong(event.id, strongEnabled, hex)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** 事件/截止/待办/提醒 → 自建色块（绿=日程、橙=待办、紫=截止、青=提醒）。 */
private fun buildOwnBlocks(
    events: List<CalendarEventEntity>,
    tasks: List<CalendarTaskEntity>,
    todos: List<TodoEntity>,
    reminders: List<ReminderItemEntity>,
    weekStart: LocalDate,
    zone: ZoneId
): List<TimetableBlock> {
    val blocks = ArrayList<TimetableBlock>()
    fun addSpan(
        dayIndex: Int,
        startMinute: Int,
        endMinute: Int,
        title: String,
        color: Color,
        typeLabel: String
    ) {
        if (startMinute >= endMinute) return
        blocks += TimetableBlock(
            dayIndex = dayIndex,
            startMinute = startMinute.coerceIn(0, 1440),
            endMinute = endMinute.coerceIn(0, 1440),
            title = title,
            color = color,
            isIcs = false,
            typeLabel = typeLabel
        )
    }

    events.forEach { event ->
        forEachWeekDay(event.startAt, event.endAt, weekStart, zone) { dayIndex, date ->
            if (event.allDay) {
                blocks += TimetableBlock(
                    dayIndex, 0, 1440, event.title, color = OWN_EVENT_GREEN, isIcs = false,
                    typeLabel = "日程"
                )
            } else {
                clipToDay(event.startAt, event.endAt, date, zone)?.let { (s, e) ->
                    addSpan(dayIndex, s, e, event.title, OWN_EVENT_GREEN, "日程")
                }
            }
        }
    }
    tasks.forEach { task ->
        val due = task.dueAt ?: return@forEach
        forEachWeekDay(due, due + 1, weekStart, zone) { dayIndex, date ->
            if (task.allDay) {
                blocks += TimetableBlock(
                    dayIndex, 0, 1440, "截止：${task.title}", color = OWN_TASK_PURPLE, isIcs = false,
                    typeLabel = "截止"
                )
            } else {
                clipToDay(due, due + 30 * 60_000L, date, zone)?.let { (s, e) ->
                    addSpan(dayIndex, s, e, "截止：${task.title}", OWN_TASK_PURPLE, "截止")
                }
            }
        }
    }
    todos.forEach { todo ->
        if (todo.strategy == TodoEntity.STRATEGY_WINDOW && todo.endAt != null) {
            forEachWeekDay(todo.startAt, todo.endAt, weekStart, zone) { dayIndex, date ->
                clipToDay(todo.startAt, todo.endAt, date, zone)?.let { (s, e) ->
                    addSpan(dayIndex, s, e, todo.title, OWN_TODO_ORANGE, "待办")
                }
            }
        } else {
            forEachWeekDay(todo.startAt, todo.startAt + 1, weekStart, zone) { dayIndex, date ->
                clipToDay(todo.startAt, todo.startAt + 30 * 60_000L, date, zone)
                    ?.let { (s, e) ->
                        addSpan(dayIndex, s, e, todo.title, OWN_TODO_ORANGE, "待办")
                    }
            }
        }
    }
    reminders.filter { it.enabled && it.timeMode != ReminderRules.TIME_DISPLAY_ONLY }
        .forEach { reminder ->
            (0..6).forEach { dayIndex ->
                val date = weekStart.plusDays(dayIndex.toLong())
                if (ReminderScheduleCalculator.matchesDate(reminder, date)) {
                    ReminderScheduleCalculator.slotsOnDate(reminder, date, zone).forEach { slot ->
                        val start = slot.minuteOfDay
                        blocks += TimetableBlock(
                            dayIndex = dayIndex,
                            startMinute = start,
                            endMinute = min(start + 15, 1440),
                            title = reminder.title?.takeIf { it.isNotBlank() } ?: "提醒",
                            color = OWN_REMINDER_TEAL,
                            isIcs = false,
                            typeLabel = "提醒"
                        )
                    }
                }
            }
        }
    return blocks
}

/** ICS 实例 → 蓝色忙块；跨天事件按日裁剪。 */
private fun buildIcsBlocks(
    occurrences: List<IcsEngine.IcsOccurrence>,
    weekStart: LocalDate,
    zone: ZoneId
): List<TimetableBlock> {
    val blocks = ArrayList<TimetableBlock>()
    occurrences.forEach { occ ->
        forEachWeekDay(occ.startAt, occ.endAt, weekStart, zone) { dayIndex, date ->
            if (occ.allDay) {
                blocks += TimetableBlock(
                    dayIndex, 0, 1440, occ.title, color = ICS_BLUE,
                    location = occ.location,
                    isIcs = true, transparent = occ.transparent, typeLabel = "Outlook",
                    eventId = occ.eventId
                )
            } else {
                clipToDay(occ.startAt, occ.endAt, date, zone)?.let { (s, e) ->
                    blocks += TimetableBlock(
                        dayIndex, s, e, occ.title, color = ICS_BLUE,
                        location = occ.location,
                        isIcs = true, transparent = occ.transparent, typeLabel = "Outlook",
                        eventId = occ.eventId
                    )
                }
            }
        }
    }
    return blocks
}

/** 事件在周内覆盖的每一天回调一次（含周首尾裁剪）。 */
private inline fun forEachWeekDay(
    startAt: Long,
    endAt: Long,
    weekStart: LocalDate,
    zone: ZoneId,
    onDay: (dayIndex: Int, date: LocalDate) -> Unit
) {
    val first = maxOf(
        Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate(),
        weekStart
    )
    val last = minOf(
        Instant.ofEpochMilli((endAt - 1).coerceAtLeast(startAt)).atZone(zone).toLocalDate(),
        weekStart.plusDays(6)
    )
    var date = first
    while (!date.isAfter(last)) {
        val dayIndex = ChronoUnit.DAYS.between(weekStart, date).toInt()
        if (dayIndex in 0..6) onDay(dayIndex, date)
        date = date.plusDays(1)
    }
}

/** 区间裁剪到某一天，返回（起、止）分钟；无重叠返回 null。 */
private fun clipToDay(
    startAt: Long,
    endAt: Long,
    date: LocalDate,
    zone: ZoneId
): Pair<Int, Int>? {
    val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val s = max(startAt, dayStart)
    val e = min(endAt, dayEnd)
    if (e <= s) return null
    val startMinute = ((s - dayStart) / 60_000L).toInt()
    val endMinute = ((e - dayStart) / 60_000L).toInt()
    if (endMinute <= startMinute) return null
    return startMinute to endMinute
}

/** 同一天内重叠的块并排分道；只有真正重叠的簇才分道压窄，互不重叠的块保持全宽。 */
private fun withLanes(blocks: List<TimetableBlock>): List<TimetableBlock> {
    val result = ArrayList<TimetableBlock>(blocks.size)
    blocks.groupBy { it.dayIndex }.forEach { (_, dayBlocks) ->
        val sorted = dayBlocks.sortedBy { it.startMinute }
        // 先按传递重叠分簇：新块起点不早于当前簇的最晚终点则另起一簇，簇间互不重叠。
        val clusters = ArrayList<MutableList<TimetableBlock>>()
        var clusterEnd = Int.MIN_VALUE
        sorted.forEach { block ->
            if (clusters.isEmpty() || block.startMinute >= clusterEnd) {
                clusters += mutableListOf(block)
                clusterEnd = block.endMinute
            } else {
                clusters.last() += block
                if (block.endMinute > clusterEnd) clusterEnd = block.endMinute
            }
        }
        clusters.forEach { cluster ->
            val laneEnds = ArrayList<Int>()
            val assigned = ArrayList<Pair<TimetableBlock, Int>>()
            cluster.forEach { block ->
                var lane = laneEnds.indexOfFirst { it <= block.startMinute }
                if (lane == -1) {
                    laneEnds += block.endMinute
                    lane = laneEnds.size - 1
                } else {
                    laneEnds[lane] = block.endMinute
                }
                assigned += block to lane
            }
            val laneCount = laneEnds.size
            assigned.forEach { (block, lane) ->
                result += block.copy(lane = lane, lanes = laneCount)
            }
        }
    }
    return result
}
