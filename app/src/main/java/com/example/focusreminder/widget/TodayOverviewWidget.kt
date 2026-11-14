package com.example.focusreminder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 整卡点击：带 open_route extra 进入 APP 总览（日历）页。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")

/** 胶囊钮：切到指定模式。经自定义广播（含 INCLUDE_STOPPED_PACKAGES，冷进程可达）。 */

/** 语义色：支出红 / 收入绿，深浅色各自取值（与 APP 内 0xFFE53935 / 0xFF2E7D32 同源）。 */
private val ExpenseColor = DayNightColorProvider(day = Color(0xFFE53935), night = Color(0xFFEF9A9A))
private val IncomeColor = DayNightColorProvider(day = Color(0xFF2E7D32), night = Color(0xFF9CD49A))
private val MutedColor = DayNightColorProvider(day = Color(0x8A000000), night = Color(0x8AFFFFFF))
private val OngoingBackground = DayNightColorProvider(day = Color(0x1A2E7D32), night = Color(0x339CD49A))

class TodayOverviewWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = renderMutex.withLock {
        // 胶囊切换触发的快速路径：用当日快照+新模式渲染，不重查 Room（~1s 内）；
        // 普通刷新走全量 load() 并落快照，供下次切换使用
        val fastMode = consumePendingFastMode()
        var data = if (fastMode != null) {
            WidgetSnapshotCache.load(context)
                ?.withFreshOngoing()
                ?.copy(mode = fastMode)
                ?: TodayOverviewData.load(context)
        } else {
            TodayOverviewData.load(context)
        }
        // 兜底：load 期间模式可能已被切换广播改写，以 DataStore 当前值为准
        val currentMode = WidgetModePrefs.get(context)
        if (data.mode != currentMode) data = data.copy(mode = currentMode)
        if (fastMode == null) {
            WidgetSnapshotCache.save(context, data)
        }
        provideContent {
            GlanceTheme {
                TodayOverviewContent(data)
            }
        }
    }

    /** 快照里 ongoing/remainingCount 是上次 load 时算的，渲染前按当前时刻重算。 */
    private fun TodayOverviewData.withFreshOngoing(): TodayOverviewData {
        val now = System.currentTimeMillis()
        val schedule = schedule.map { it.copy(ongoing = now >= it.startAt && now < it.endAt) }
        return copy(schedule = schedule, remainingCount = schedule.count { it.startAt > now })
    }

    companion object {
        /**
         * 渲染串行锁：系统触发的重渲染（如进程重启后的 APPWIDGET_UPDATE）与胶囊
         * 切换的快速渲染可能并发，慢的全量渲染若后推完会把切换结果顶回去
         * （真机实测复现）。互斥锁保证最后推送的一定是最新请求。
         */
        internal val renderMutex = Mutex()

        /**
         * 胶囊广播设置：下次渲染走快照快速路径。同进程传递（冷进程时广播
         * receiver 与本次 updateAll 也在同一新进程），@Volatile 保证可见性。
         */
        @Volatile
        internal var pendingFastMode: String? = null

        private fun consumePendingFastMode(): String? =
            pendingFastMode.also { pendingFastMode = null }
    }
}

class TodayOverviewReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayOverviewWidget()
}

@Composable
private fun TodayOverviewContent(data: TodayOverviewData) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .clickable(
                actionStartActivity<ComposeShellActivity>(
                    actionParametersOf(OpenRouteParam to "calendar")
                )
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        HeaderRow(data)
        StatsRow(data)
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(1.dp)
                .background(GlanceTheme.colors.surface)
        ) {}
        SwitchRow(data)
        if (data.mode == WIDGET_MODE_TODO) {
            TodoSection(data)
        } else {
            ScheduleSection(data)
        }
    }
}

@Composable
private fun HeaderRow(data: TodayOverviewData) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = data.dateLabel,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = GlanceTheme.colors.onBackground
            ),
            modifier = GlanceModifier.defaultWeight()
        )
        Image(
            provider = ImageProvider(R.drawable.ic_launcher_legacy),
            contentDescription = null,
            modifier = GlanceModifier.size(14.dp)
        )
        Spacer(modifier = GlanceModifier.width(4.dp))
        Text(
            text = "时账",
            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onBackground)
        )
    }
}

@Composable
private fun StatsRow(data: TodayOverviewData) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            StatColumn("支出", widgetMoney(data.expenseCents), ExpenseColor)
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            StatColumn("收入", widgetMoney(data.incomeCents), IncomeColor)
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            StatColumn("结余", widgetMoney(data.balanceCents), GlanceTheme.colors.onBackground)
        }
    }
}

@Composable
private fun StatColumn(
    label: String,
    value: String,
    valueColor: ColorProvider
) {
    Column {
        Text(
            text = label,
            style = TextStyle(fontSize = 10.sp, color = MutedColor)
        )
        Text(
            text = value,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = valueColor),
            maxLines = 1
        )
    }
}

@Composable
private fun SwitchRow(data: TodayOverviewData) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp),
        horizontalAlignment = Alignment.End
    ) {
        Spacer(modifier = GlanceModifier.defaultWeight())
        ModePill("日程", data.mode == WIDGET_MODE_SCHEDULE, WIDGET_MODE_SCHEDULE)
        Spacer(modifier = GlanceModifier.width(6.dp))
        ModePill("待办", data.mode == WIDGET_MODE_TODO, WIDGET_MODE_TODO)
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, mode: String) {
    val background = if (selected) {
        GlanceTheme.colors.primary
    } else {
        GlanceTheme.colors.surface
    }
    val content = if (selected) {
        GlanceTheme.colors.onPrimary
    } else {
        GlanceTheme.colors.onSurface
    }
    Box(
        modifier = GlanceModifier
            // 命中区=胶囊本体（48×28dp，Material 最小触控目标）：背景直接放在
            // 可点击框上，涟漪与外形一致。真机日志实锤 3.7mm 高的胶囊脱靶率
            // 极高——脱靶落到整卡点击会误开 APP，用户感知为「点了没反应」
            .width(48.dp)
            .height(28.dp)
            .background(background)
            .cornerRadius(12.dp)
            .clickable(actionSendBroadcast(WidgetModeReceiver.switchIntent(mode))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = content
            )
        )
    }
}

@Composable
private fun ScheduleSection(data: TodayOverviewData) {
    if (data.schedule.isEmpty()) {
        SectionEmpty("今天没有日程")
        return
    }
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        data.schedule.take(2).forEach { item ->
            ScheduleRow(item)
        }
        if (data.remainingCount > 0) {
            Text(
                text = "还有 ${data.remainingCount} 项未开始",
                style = TextStyle(fontSize = 10.sp, color = MutedColor),
                modifier = GlanceModifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun ScheduleRow(item: WidgetScheduleItem) {
    val timeColor = if (item.ongoing) IncomeColor else MutedColor
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .then(
                if (item.ongoing) {
                    GlanceModifier.background(OngoingBackground).cornerRadius(8.dp)
                } else {
                    GlanceModifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = formatTime(item.startAt),
            style = TextStyle(fontSize = 11.sp, color = timeColor),
            modifier = GlanceModifier.width(40.dp)
        )
        Box(
            modifier = GlanceModifier
                .size(6.dp)
                .background(IncomeColor)
                .cornerRadius(3.dp)
        ) {}
        Spacer(modifier = GlanceModifier.width(6.dp))
        Text(
            text = item.title,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (item.ongoing) FontWeight.Bold else FontWeight.Normal,
                color = if (item.ongoing) {
                    IncomeColor
                } else {
                    GlanceTheme.colors.onBackground
                }
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        if (item.ongoing) {
            Text(
                text = "进行中",
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = IncomeColor)
            )
        }
    }
}

@Composable
private fun TodoSection(data: TodayOverviewData) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (data.totalCount == 0) "今天没有待办" else "今日进度 ${data.doneCount}/${data.totalCount}",
                style = TextStyle(fontSize = 10.sp, color = MutedColor),
                modifier = GlanceModifier.defaultWeight()
            )
            LinearProgressIndicator(
                progress = if (data.totalCount == 0) 0f else data.doneCount.toFloat() / data.totalCount,
                modifier = GlanceModifier.width(90.dp).height(4.dp),
                color = GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.surface
            )
        }
        if (data.todos.isEmpty()) {
            if (data.totalCount > 0) {
                SectionEmpty("全部完成 🎉")
            }
        } else {
            data.todos.forEach { todo ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = todo.timeLabel ?: "--:--",
                        style = TextStyle(fontSize = 11.sp, color = MutedColor),
                        modifier = GlanceModifier.width(40.dp)
                    )
                    Box(
                        modifier = GlanceModifier
                            .size(6.dp)
                            .background(GlanceTheme.colors.secondary)
                            .cornerRadius(3.dp)
                    ) {}
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = todo.title,
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = GlanceTheme.colors.onBackground
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionEmpty(text: String) {
    Box(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = TextStyle(fontSize = 11.sp, color = MutedColor))
    }
}

private fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
