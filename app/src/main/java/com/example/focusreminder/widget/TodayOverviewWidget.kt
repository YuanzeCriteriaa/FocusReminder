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
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionRunCallback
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

/** 整卡点击：带 open_route extra 进入 APP 总览（日历）页。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")

/** 模式切换广播的参数。 */
private val SwitchModeParam = ActionParameters.Key<String>("widget_mode")

/** 语义色：支出红 / 收入绿，深浅色各自取值（与 APP 内 0xFFE53935 / 0xFF2E7D32 同源）。 */
private val ExpenseColor = DayNightColorProvider(day = Color(0xFFE53935), night = Color(0xFFEF9A9A))
private val IncomeColor = DayNightColorProvider(day = Color(0xFF2E7D32), night = Color(0xFF9CD49A))
private val MutedColor = DayNightColorProvider(day = Color(0x8A000000), night = Color(0x8AFFFFFF))
private val OngoingBackground = DayNightColorProvider(day = Color(0x1A2E7D32), night = Color(0x339CD49A))

class TodayOverviewWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = TodayOverviewData.load(context)
        provideContent {
            GlanceTheme {
                TodayOverviewContent(data)
            }
        }
    }
}

class TodayOverviewReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayOverviewWidget()
}

/** 胶囊钮：切换 日程|待办，选择持久化后立即重绘。 */
class SwitchModeAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val mode = parameters[SwitchModeParam] ?: return
        WidgetModePrefs.set(context, mode)
        TodayOverviewWidget().update(context, glanceId)
    }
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
            .background(background)
            .cornerRadius(15.dp)
            .clickable(actionRunCallback<SwitchModeAction>(actionParametersOf(SwitchModeParam to mode)))
            // 热区加大：3dp 内边距时胶囊仅 ~4mm 高，手指易点偏落到整卡点击（打开 APP）
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 12.sp,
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
