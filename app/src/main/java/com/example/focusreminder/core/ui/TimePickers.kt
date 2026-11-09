package com.example.focusreminder.core.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged

data class DurationSpecial(
    val label: String,
    val key: String
)

/**
 * 统一的时长选择：时/分/秒滚轮 + 场景快捷项 + 可选特殊值（到明天/一直）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DurationPickerDialog(
    title: String,
    initialMillis: Long,
    quickOptions: List<Long>,
    quickLabels: List<String>? = null,
    showHours: Boolean = true,
    showMinutes: Boolean = true,
    showSeconds: Boolean = false,
    maxMillis: Long = 24L * 60L * 60L * 1000L,
    specialOptions: List<DurationSpecial> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onSpecial: (String) -> Unit = {}
) {
    val safeMax = maxMillis.coerceAtLeast(1_000L)
    val clampedInitial = initialMillis.coerceIn(0L, safeMax)
    var hours by remember { mutableIntStateOf((clampedInitial / 3_600_000L).toInt()) }
    var minutes by remember {
        mutableIntStateOf(((clampedInitial % 3_600_000L) / 60_000L).toInt())
    }
    var seconds by remember {
        mutableIntStateOf(((clampedInitial % 60_000L) / 1_000L).toInt())
    }

    fun totalMillis(): Long {
        val h = if (showHours) hours else 0
        val m = if (showMinutes) minutes else 0
        val s = if (showSeconds) seconds else 0
        return (h * 3_600_000L + m * 60_000L + s * 1_000L).coerceIn(0L, safeMax)
    }

    fun applyMillis(value: Long) {
        val clamped = value.coerceIn(0L, safeMax)
        if (showHours) hours = (clamped / 3_600_000L).toInt()
        if (showMinutes) minutes = ((clamped % 3_600_000L) / 60_000L).toInt()
        if (showSeconds) seconds = ((clamped % 60_000L) / 1_000L).toInt()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (quickOptions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickOptions.forEachIndexed { index, option ->
                            FilterChip(
                                selected = totalMillis() == option,
                                onClick = { applyMillis(option) },
                                label = {
                                    Text(
                                        quickLabels?.getOrNull(index)
                                            ?: formatDurationLabel(option)
                                    )
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showHours) {
                            WheelColumn(
                                values = (0..(safeMax / 3_600_000L).toInt()).map(Int::toString),
                                selectedIndex = hours,
                                onSelected = { hours = it },
                                modifier = Modifier.weight(1f)
                            )
                            WheelSeparator()
                        }
                        if (showMinutes) {
                            WheelColumn(
                                values = (0..59).map { it.toString().padStart(2, '0') },
                                selectedIndex = minutes.coerceIn(0, 59),
                                onSelected = { minutes = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (showSeconds) {
                            WheelSeparator()
                            WheelColumn(
                                values = (0..59).map { it.toString().padStart(2, '0') },
                                selectedIndex = seconds.coerceIn(0, 59),
                                onSelected = { seconds = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = { onConfirm(totalMillis()) }) { Text("确定") }
                }
                if (specialOptions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        specialOptions.forEach { option ->
                            TextButton(
                                onClick = { onSpecial(option.key) },
                                modifier = Modifier.weight(1f)
                            ) { Text(option.label) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WheelColumn(
    values: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = selectedIndex.coerceIn(values.indices)
    )
    val fling = rememberSnapFlingBehavior(state)
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onSelected(it.coerceIn(values.indices)) }
    }
    LaunchedEffect(selectedIndex) {
        if (state.firstVisibleItemIndex != selectedIndex) {
            state.scrollToItem(selectedIndex.coerceIn(values.indices))
        }
    }
    LazyColumn(
        state = state,
        flingBehavior = fling,
        modifier = modifier.height(170.dp),
        contentPadding = PaddingValues(vertical = 64.dp)
    ) {
        itemsIndexed(values) { index, value ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (index == selectedIndex) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun WheelSeparator() {
    Text(
        ":",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 2.dp)
    )
}

fun formatDurationLabel(millis: Long): String {
    val totalSeconds = millis / 1000L
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0L && minutes > 0L -> "${hours}小时${minutes}分"
        hours > 0L -> "${hours}小时"
        minutes > 0L && seconds > 0L -> "${minutes}分${seconds}秒"
        minutes > 0L -> "${minutes}分钟"
        else -> "${seconds}秒"
    }
}

/**
 * 只读时长字段：点击打开统一滚轮；显示与快捷项使用同一格式。
 */
@Composable
fun DurationPickerField(
    label: String,
    valueMillis: Long,
    quickOptions: List<Long>,
    quickLabels: List<String>? = null,
    modifier: Modifier = Modifier,
    showHours: Boolean = true,
    showMinutes: Boolean = true,
    showSeconds: Boolean = false,
    maxMillis: Long = 24L * 60L * 60L * 1000L,
    onChange: (Long) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedTextField(
            value = formatDurationLabel(valueMillis),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Outlined.Schedule, contentDescription = "选择$label")
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showPicker = true }
        )
    }
    if (showPicker) {
        DurationPickerDialog(
            title = label,
            initialMillis = valueMillis,
            quickOptions = quickOptions,
            quickLabels = quickLabels,
            showHours = showHours,
            showMinutes = showMinutes,
            showSeconds = showSeconds,
            maxMillis = maxMillis,
            onDismiss = { showPicker = false },
            onConfirm = {
                onChange(it)
                showPicker = false
            }
        )
    }
}

/**
 * 统一的间隔选择：常用快捷芯片 + 数值滚轮（随单位收窄）+ 单位滚轮，用于「每 N 单位」类配置。
 *
 * @param unitMaxCounts 与 [unitLabels] 一一对应的滚轮上限（如小时最多 48、天最多 30）。
 * @param quickOptions 常用快捷项，元素为 (count, unitIndex)，标签自动生成为「每 N 单位」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IntervalPickerDialog(
    title: String,
    initialCount: Int,
    initialUnitIndex: Int,
    unitLabels: List<String>,
    unitMaxCounts: List<Int> = List(unitLabels.size) { 999 },
    quickOptions: List<Pair<Int, Int>> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (count: Int, unitIndex: Int) -> Unit
) {
    fun maxCountOf(unitIndex: Int): Int =
        unitMaxCounts.getOrElse(unitIndex) { 999 }.coerceAtLeast(1)

    var count by remember {
        mutableIntStateOf(initialCount.coerceIn(1, maxCountOf(initialUnitIndex)))
    }
    var unitIndex by remember { mutableIntStateOf(initialUnitIndex.coerceIn(unitLabels.indices)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (quickOptions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickOptions.forEach { (optionCount, optionUnit) ->
                            FilterChip(
                                selected = count == optionCount && unitIndex == optionUnit,
                                onClick = {
                                    count = optionCount.coerceIn(1, maxCountOf(optionUnit))
                                    unitIndex = optionUnit
                                },
                                label = {
                                    Text("每 $optionCount ${unitLabels.getOrElse(optionUnit) { "" }}")
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WheelColumn(
                            values = (1..maxCountOf(unitIndex)).map(Int::toString),
                            selectedIndex = count - 1,
                            onSelected = { count = it + 1 },
                            modifier = Modifier.weight(1f)
                        )
                        WheelSeparator()
                        WheelColumn(
                            values = unitLabels,
                            selectedIndex = unitIndex,
                            onSelected = { selected ->
                                unitIndex = selected
                                count = count.coerceAtMost(maxCountOf(selected))
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = { onConfirm(count, unitIndex) }) { Text("确定") }
                }
            }
        }
    }
}

/**
 * 只读间隔字段：点击打开统一滚轮；显示「每 N 单位」。
 */
@Composable
fun IntervalPickerField(
    label: String,
    count: Int,
    unitLabels: List<String>,
    unitIndex: Int,
    unitMaxCounts: List<Int> = List(unitLabels.size) { 999 },
    quickOptions: List<Pair<Int, Int>> = emptyList(),
    modifier: Modifier = Modifier,
    onChange: (count: Int, unitIndex: Int) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    val unitLabel = unitLabels.getOrElse(unitIndex) { unitLabels.firstOrNull() ?: "" }
    Box(modifier = modifier) {
        OutlinedTextField(
            value = "每 $count $unitLabel",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Outlined.Schedule, contentDescription = "选择$label")
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showPicker = true }
        )
    }
    if (showPicker) {
        IntervalPickerDialog(
            title = label,
            initialCount = count,
            initialUnitIndex = unitIndex,
            unitLabels = unitLabels,
            unitMaxCounts = unitMaxCounts,
            quickOptions = quickOptions,
            onDismiss = { showPicker = false },
            onConfirm = { newCount, newUnitIndex ->
                onChange(newCount, newUnitIndex)
                showPicker = false
            }
        )
    }
}

/**
 * 只读时刻字段（24 小时制，分钟精度），点击打开时间盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeOfDayField(
    label: String,
    minuteOfDay: Int,
    modifier: Modifier = Modifier,
    onTimeChange: (Int) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedTextField(
            value = formatMinuteOfDay(minuteOfDay),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Outlined.Schedule, contentDescription = "选择$label")
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showPicker = true }
        )
    }
    if (showPicker) {
        TimeOfDayPickerDialog(
            title = label,
            initialMinute = minuteOfDay,
            onDismiss = { showPicker = false },
            onConfirm = {
                onTimeChange(it)
                showPicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeOfDayPickerDialog(
    title: String,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val safe = initialMinute.coerceIn(0, 24 * 60 - 1)
    val state = rememberTimePickerState(
        initialHour = safe / 60,
        initialMinute = safe % 60,
        is24Hour = true
    )
    TimePickerDialog(
        title = { Text(title) },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    ) {
        TimePicker(state = state)
    }
}

fun formatMinuteOfDay(minuteOfDay: Int): String {
    val safe = minuteOfDay.coerceIn(0, 24 * 60 - 1)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

/**
 * 只读日期时间字段：点击先选日期，再选时间；allDay 只选日期。
 * 统一 24 小时制、分钟精度，显示 yyyy-MM-dd HH:mm。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimePickerField(
    label: String,
    epochMillis: Long,
    allDay: Boolean = false,
    modifier: Modifier = Modifier,
    onDateTimeChange: (Long) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val current = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val cfgLocale = LocalConfiguration.current.locales[0]
    val pickerLocale = remember(cfgLocale) {
        if (cfgLocale.language == "zh") {
            Locale.TAIWAN
        } else {
            cfgLocale
        }
    }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf(current.toLocalDate()) }

    val display = if (allDay) {
        current.toLocalDate().format(DATE_FORMAT)
    } else {
        current.format(DATETIME_FORMAT)
    }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = display,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = "选择$label")
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showDate = true }
        )
    }

    if (showDate) {
        val initialSelectedMillis = current.toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val state = remember(pickerLocale, initialSelectedMillis) {
            DatePickerState(
                locale = pickerLocale,
                initialSelectedDateMillis = initialSelectedMillis
            )
        }
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = state.selectedDateMillis
                            ?: current.toLocalDate()
                                .atStartOfDay(ZoneOffset.UTC)
                                .toInstant()
                                .toEpochMilli()
                        pickedDate = Instant.ofEpochMilli(selected)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                        showDate = false
                        if (allDay) {
                            onDateTimeChange(
                                pickedDate.atStartOfDay(zone).toInstant().toEpochMilli()
                            )
                        } else {
                            showTime = true
                        }
                    }
                ) { Text("下一步") }
            },
            dismissButton = {
                TextButton(onClick = { showDate = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showTime) {
        val initialTime = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
        val timeState = rememberTimePickerState(
            initialHour = initialTime.hour,
            initialMinute = initialTime.minute,
            is24Hour = true
        )
        TimePickerDialog(
            title = { Text("选择时间") },
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val time = LocalTime.of(timeState.hour, timeState.minute)
                        onDateTimeChange(
                            pickedDate.atTime(time).atZone(zone).toInstant().toEpochMilli()
                        )
                        showTime = false
                    }
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showTime = false }) { Text("取消") }
            }
        ) {
            TimePicker(state = timeState)
        }
    }
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
private val DATETIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())
