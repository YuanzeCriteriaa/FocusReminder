package com.example.focusreminder.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.todo.data.TodoPolicy
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 整卡跳转：open_route 进日历页，calendar_page 直达第二页（Outlook 课表）。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")
private val CalendarPageParam = ActionParameters.Key<String>("calendar_page")

/** 进行中行底色（与 B 卡蓝格同族）：日间浅蓝、夜间深蓝。 */
private val OngoingBg = DayNightColorProvider(day = Color(0xFFDCE8FB), night = Color(0xFF2A3B52))

/** 强调色（进行中文字/下一节行）：课表蓝的深浅色两档。 */
private val AccentColor = DayNightColorProvider(day = Color(0xFF1565C0), night = Color(0xFF7FB2FF))

/** 次要文字（时间/地点）：约 60% 前景。 */
private val SecondaryText = DayNightColorProvider(day = Color(0x99000000), night = Color(0x99FFFFFF))

/** 类型标签语义色（对齐周课表：ICS 蓝/日程绿/截止紫/提醒青/代办橙/作业红），日浅夜深。 */
private val TypeIcsColor = AccentColor
private val TypeEventColor = DayNightColorProvider(day = Color(0xFF2E7D32), night = Color(0xFF81C784))
private val TypeTaskColor = DayNightColorProvider(day = Color(0xFF6A1B9A), night = Color(0xFFCE93D8))
private val TypeReminderColor = DayNightColorProvider(day = Color(0xFF00838F), night = Color(0xFF4DD0E1))
private val TypeTodoColor = DayNightColorProvider(day = Color(0xFFE65100), night = Color(0xFFFFB74D))
private val TypeAssignmentColor = DayNightColorProvider(day = Color(0xFFC62828), night = Color(0xFFEF9A9A))

private fun PlanType.label(): String = when (this) {
    PlanType.ICS_EVENT, PlanType.EVENT -> "日程"
    PlanType.TASK -> "截止"
    PlanType.REMINDER -> "提醒"
    PlanType.TODO -> "代办"
    PlanType.ASSIGNMENT -> "作业"
}

@Composable
private fun PlanType.labelColor() = when (this) {
    PlanType.ICS_EVENT -> TypeIcsColor
    PlanType.EVENT -> TypeEventColor
    PlanType.TASK -> TypeTaskColor
    PlanType.REMINDER -> TypeReminderColor
    PlanType.TODO -> TypeTodoColor
    PlanType.ASSIGNMENT -> TypeAssignmentColor
}

/** C 卡渲染数据：今日安排五类事项快照（v2.9.10 改版，原「今日课表」仅 ICS）。 */
private data class TodayTimetableData(
    val model: TodayPlanCardModel?,
    val triggerAtMillis: Long?, // 下一次需要重渲染的时刻（0点/各类事项边界），null=无
) {
    companion object {
        suspend fun load(context: Context): TodayTimetableData {
            val app = context.applicationContext as? FocusBookApplication
                ?: return TodayTimetableData(null, null)
            return runCatching {
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
                val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val now = System.currentTimeMillis()
                val c = app.container

                val todayOccs = c.icsRepository.occurrencesBetween(dayStart, dayEnd)
                val tomorrowOccs = c.icsRepository.occurrencesBetween(
                    dayEnd,
                    today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
                )

                // 自建日程：与今天有重叠的启用日程
                val planEvents = c.calendarRepository.allEvents()
                    .filter { it.enabled && it.startAt < dayEnd && it.endAt > dayStart }
                    .map {
                        PlanEvent(
                            title = it.title,
                            location = it.location,
                            allDay = it.allDay,
                            startAt = it.startAt,
                            endAt = it.endAt,
                            fromIcs = false,
                        )
                    }

                // 截止：未完成 && 有截止时刻（今日到期+已过期，口径见 TodayPlanCardLogic）
                val planTasks = c.calendarRepository.allTasks()
                    .filter { it.enabled && it.completedAt == null && it.dueAt != null }
                    .map { PlanTask(it.title, it.dueAt) }

                // 提醒：待确认 occurrence + 今天稍后触发的启用提醒
                val reminderItems = c.reminderRepository.loadAll()
                val titleById = reminderItems.associate { it.id to it.title }
                val planReminders = buildList {
                    c.reminderRepository.loadPendingOccurrences().forEach { occ ->
                        add(
                            PlanReminder(
                                title = titleById[occ.reminderId] ?: "提醒",
                                slotAt = occ.scheduledAt,
                                pending = true,
                            )
                        )
                    }
                    reminderItems.filter { it.enabled }.forEach { item ->
                        val slot = ReminderScheduleCalculator.nextSlot(item, now, zone)
                            ?: return@forEach
                        if (slot.date == today) {
                            add(
                                PlanReminder(
                                    title = item.title ?: "提醒",
                                    slotAt = slot.scheduledAt,
                                    pending = false,
                                )
                            )
                        }
                    }
                }

                // 代办：全部未完成；触发时刻用 TodoPolicy，窗口常驻中标 ongoing
                val planTodos = c.todoRepository.loadAll()
                    .filter { it.enabled && it.completedAt == null }
                    .map { todo ->
                        PlanTodo(
                            title = todo.title,
                            fireAt = TodoPolicy.nextFireAt(todo, now),
                            ongoing = todo.strategy == TodoEntity.STRATEGY_WINDOW &&
                                todo.startAt <= now && (todo.endAt == null || now < todo.endAt),
                            windowEndAt = todo.endAt,
                        )
                    }

                // 作业：未完成（含已过期，口径同通知栏汇总）
                val planAssignments = c.assignmentRepository.loadUnfinished()
                    .map { PlanAssignment(it.title, it.course, it.dueAt) }

                val model = TodayPlanCardLogic.build(
                    todayOccs, tomorrowOccs, planEvents, planTasks,
                    planReminders, planTodos, planAssignments, now, zone
                )
                val trigger = TodayPlanCardLogic.nextTriggerAt(
                    todayOccs, planEvents, planTasks, planReminders,
                    planTodos, planAssignments, now, dayEnd
                )
                TodayTimetableData(model, trigger)
            }.getOrDefault(TodayTimetableData(null, null))
        }
    }
}

/**
 * C 今日安排卡（4×2，v2.9.10 改版）：五类事项（日程/截止/提醒/代办/作业）按时间
 * 混排 + 动态行数（LocalSize 按卡片实际高度算直显上限，修「只显示 3 条」）。
 * 遵守 v2.9.6 系列 B/C/D 强制约束（HANDOFF）：
 * 1. 卡片只做「状态展示 + 跳转入口」——整卡点击进 APP 课表页，无点击后画面变化的交互；
 * 2. provideGlance 全程持 renderMutex；
 * 3. 跨天/事项边界由精确闹钟（WidgetTimetableScheduler）重渲染，倒计时是渲染时
 *    快照文案，不在 Glance 里做定时器。
 */
class TodayTimetableWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = renderMutex.withLock {
        val data = TodayTimetableData.load(context)
        data.triggerAtMillis?.let { WidgetTimetableScheduler.scheduleNext(context, it) }
        provideContent {
            GlanceTheme {
                TodayTimetableContent(data)
            }
        }
    }

    companion object {
        /** 渲染串行锁：与 B 卡同思路，本卡独立一把。 */
        internal val renderMutex = Mutex()
    }
}

class TodayTimetableReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayTimetableWidget()
}

@Composable
private fun TodayTimetableContent(data: TodayTimetableData) {
    val model = data.model
    // 动态行数（v2.9.10 实机校准）：OPPO 启动器不回报实际尺寸——LocalSize 恒=
    // info XML 最小值 250x110dp，而 4×2 实际放置=310x146dp。实测行高 ~17.5dp、
    // 头部+底部预留 ~52dp；146dp 卡可放 5 行+底栏，故下限兜底 5 行铺满当前卡；
    // LocalSize 若回报更大高度（改小行高后部分 ROM 可信）则按其多排。
    val widgetHeightDp = LocalSize.current.height.value
    val maxRows = ((widgetHeightDp - 52f) / 17.5f).toInt().coerceIn(5, 12)
    android.util.Log.d("WidgetPlan", "LocalSize=${LocalSize.current} maxRows=$maxRows rows=${model?.rows?.size ?: 0}")
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .clickable(
                actionStartActivity<ComposeShellActivity>(
                    actionParametersOf(
                        OpenRouteParam to "calendar",
                        CalendarPageParam to "1"
                    )
                )
            )
    ) {
        // 标题居中，与 B 卡对称
        Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = model?.dateText ?: "今日安排",
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlanceTheme.colors.onBackground
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(4.dp))

        val allRows = model?.rows.orEmpty()
        val rows = allRows.take(maxRows)
        if (model == null || allRows.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (model == null) "无法加载" else "今天没有安排",
                    style = TextStyle(fontSize = 12.sp, color = SecondaryText),
                    maxLines = 1
                )
            }
        } else {
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                rows.forEach { row -> PlanRowView(row) }
            }
        }

        val nextText = model?.nextText
        val hiddenCount = model?.hiddenCount(rows.size) ?: 0
        if (nextText != null || hiddenCount > 0) {
            Spacer(modifier = GlanceModifier.height(3.dp))
            // Row 带 weighted 子元素必须显式 fillMaxWidth（Glance/Flexbox 行宽默认收缩）
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (nextText != null) {
                    Text(
                        text = nextText,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = AccentColor),
                        maxLines = 1
                    )
                }
                if (hiddenCount > 0) {
                    Text(
                        text = "+${hiddenCount}项",
                        style = TextStyle(fontSize = 10.sp, color = SecondaryText),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanRowView(row: PlanRow) {
    // 进行中整行高亮底色；未进行的行留透明但保持同 padding，避免行高跳动
    val rowModifier = if (row.ongoing) {
        GlanceModifier.fillMaxWidth().background(OngoingBg).cornerRadius(6.dp)
    } else {
        GlanceModifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = row.timeText,
            style = TextStyle(
                fontSize = 10.sp,
                color = if (row.ongoing) AccentColor else SecondaryText
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.width(5.dp))
        Text(
            text = row.type.label(),
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Medium, color = row.type.labelColor()),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.width(4.dp))
        Text(
            text = row.title,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = if (row.ongoing) FontWeight.Bold else FontWeight.Medium,
                color = GlanceTheme.colors.onBackground
            ),
            maxLines = 1
        )
        if (row.subtitle != null) {
            Text(
                text = row.subtitle,
                style = TextStyle(fontSize = 9.sp, color = SecondaryText),
                maxLines = 1
            )
        }
    }
}

/**
 * C 卡精确闹钟刷新：0 点跨天 + 五类事项今天的边界时刻（日程上下课、截止/作业
 * 到期、提醒触发、代办触发、窗口结束；触发点由 TodayPlanCardLogic 算好存在
 * 渲染数据里，provideGlance 渲染时顺手重排下一条——闹钟链随渲染自续）。
 * 复用 WidgetMidnightRefresher 模式：setExactAndAllowWhileIdle + 显式 component；
 * 30min updatePeriodMillis 与表监听（AppContainer）兜底。
 */
object WidgetTimetableScheduler {
    private const val ACTION = "com.example.focusreminder.widget.ACTION_TIMETABLE_REFRESH"
    private const val REQUEST_CODE = 42001
    private const val MIN_GAP_MILLIS = 500L

    fun scheduleNext(context: Context, triggerAtMillis: Long) {
        if (triggerAtMillis <= System.currentTimeMillis() + MIN_GAP_MILLIS) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        if (!am.canScheduleExactAlarms()) return // 未授权时靠 30min 周期兜底
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, WidgetTimetableRefreshReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
    }

    /** 不渲染、只按当前数据排下一条闹钟（Application 启动/开机/覆盖安装后调用）。 */
    suspend fun scheduleFromData(context: Context) {
        val data = TodayTimetableData.load(context)
        data.triggerAtMillis?.let { scheduleNext(context, it) }
    }
}

/** 闹钟触发：重渲染 C 卡（provideGlance 内部会排下一条闹钟）；D 摘要卡跨天清零搭同一链。 */
class WidgetTimetableRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REFRESH) return
        val pending = goAsync()
        // 别用 Glance 的 goAsync 扩展（internal），原生 goAsync + 自管协程（HANDOFF 约束 3）
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                runCatching { TodayTimetableWidget().updateAll(context) }
                runCatching { TodaySummaryWidget().updateAll(context) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.focusreminder.widget.ACTION_TIMETABLE_REFRESH"
    }
}
