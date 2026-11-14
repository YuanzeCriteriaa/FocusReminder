package com.example.focusreminder.widget

import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 分块跳转：open_route 决定落点（记账块→bookkeeping，时间块→stats）。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")

/** 上块（记账）底色：与 B 卡蓝格同族，日间浅蓝、夜间深蓝。 */
private val ExpenseBg = DayNightColorProvider(day = Color(0xFFDCE8FB), night = Color(0xFF2A3B52))

/** 下块（时间）底色：与 B 卡绿格同族，日间浅绿、夜间深绿。 */
private val TimeBg = DayNightColorProvider(day = Color(0xFFD6EFDD), night = Color(0xFF244032))

/** 块内文字：与两色底均保持对比。 */
private val OnBlockColor = DayNightColorProvider(day = Color(0xE6000000), night = Color(0xE6FFFFFF))

/** D 卡渲染数据：今日支出/专注/屏幕使用时间快照。 */
private data class TodaySummaryData(
    val model: SummaryCardModel
) {
    companion object {
        suspend fun load(context: Context): TodaySummaryData {
            val app = context.applicationContext as? FocusBookApplication
                ?: return TodaySummaryData(SummaryCardLogic.build(0, 0, 0, 0, null))
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

            // 今日支出（口径同 DailySummaryWorker：EXPENSE 合计+笔数）
            var expenseCents = 0L
            var expenseCount = 0
            runCatching {
                val expenses = app.container.bookkeepingRepository
                    .loadTransactions(dayStart, dayEnd)
                    .filter { it.type == "EXPENSE" }
                expenseCents = expenses.sumOf { it.amountCents }
                expenseCount = expenses.size
            }

            // 今日专注（单日 loadStats；rules 仅影响 appTotals 标签，此处传空即可）
            var focusMillis = 0L
            var focusCount = 0
            runCatching {
                val stats = app.container.focusStatsRepository.loadStats(today, today, emptyList())
                focusMillis = stats.dailyTotals.firstOrNull { it.date == today }?.millis ?: 0L
                focusCount = stats.sessionCount
            }

            val screenMillis = queryTodayScreenTime(context, dayStart)
            return TodaySummaryData(
                SummaryCardLogic.build(expenseCents, expenseCount, focusMillis, focusCount, screenMillis)
            )
        }

        /**
         * 全应用今日前台使用时长合计；无 PACKAGE_USAGE_STATS 权限（queryUsageStats
         * 返回 null/抛异常）返回 null → 卡片显示「--」。
         * 同一应用一天可能有多个 bucket，按包名取 max（口径同
         * FocusStatsRepository.backfillRecent），再跨应用求和。
         */
        private fun queryTodayScreenTime(context: Context, dayStartMillis: Long): Long? {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val stats = try {
                usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    dayStartMillis,
                    System.currentTimeMillis()
                )
            } catch (_: Exception) {
                return null
            }
            if (stats == null) return null
            val perPackage = mutableMapOf<String, Long>()
            for (usage in stats) {
                if (usage.lastTimeStamp <= 0L || usage.totalTimeInForeground <= 0L) continue
                perPackage[usage.packageName] = maxOf(
                    perPackage[usage.packageName] ?: 0L,
                    usage.totalTimeInForeground
                )
            }
            return perPackage.values.sum()
        }
    }
}

/**
 * D 今日摘要卡（2×2）：上块今日支出、下块专注+屏幕使用时间，分块各自跳转
 * （记账页/统计页）。遵守 v2.9.6 系列 B/C/D 强制约束（HANDOFF）：
 * 1. 无「点击后卡片画面要变」的交互——分块点击直达 APP 对应页（跳转入口）；
 * 2. provideGlance 全程持 renderMutex；
 * 3. 无自建精确闹钟——跨天清零搭 C 卡 0 点闹钟链（WidgetTimetableRefreshReceiver
 *    顺带 updateAll），即时性靠 DB 监听（book_transaction/focus_segment）+ 30min 周期兜底。
 */
class TodaySummaryWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = renderMutex.withLock {
        val data = TodaySummaryData.load(context)
        provideContent {
            GlanceTheme {
                TodaySummaryContent(data)
            }
        }
    }

    companion object {
        /** 渲染串行锁：系统重渲染与广播触发渲染并发时，最后推送=最新请求。 */
        internal val renderMutex = Mutex()
    }
}

class TodaySummaryReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodaySummaryWidget()
}

@Composable
private fun TodaySummaryContent(data: TodaySummaryData) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = "今日摘要",
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlanceTheme.colors.onBackground
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        SummaryBlock(
            background = ExpenseBg,
            route = "bookkeeping",
            modifier = GlanceModifier.fillMaxWidth().defaultWeight()
        ) {
            Text(
                text = "今日支出",
                style = TextStyle(fontSize = 10.sp, color = OnBlockColor),
                maxLines = 1
            )
            Text(
                text = data.model.expenseText,
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnBlockColor
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(3.dp))
        SummaryBlock(
            background = TimeBg,
            route = "stats",
            modifier = GlanceModifier.fillMaxWidth().defaultWeight()
        ) {
            Text(
                text = data.model.focusText,
                style = TextStyle(fontSize = 11.sp, color = OnBlockColor),
                maxLines = 1
            )
            Text(
                text = data.model.screenText,
                style = TextStyle(fontSize = 11.sp, color = OnBlockColor),
                maxLines = 1
            )
        }
    }
}

/** 摘要分块：整块可点，跳 open_route 指定页。 */
@Composable
private fun SummaryBlock(
    background: ColorProvider,
    route: String,
    modifier: GlanceModifier,
    content: @Composable () -> Unit,
) {
    Box(
        // 尺寸由调用处 modifier 决定（fillMaxWidth + defaultWeight 平分列高），不在此处 fillMaxSize
        modifier = modifier
            .background(background)
            .cornerRadius(8.dp)
            .clickable(
                actionStartActivity<ComposeShellActivity>(
                    actionParametersOf(OpenRouteParam to route)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            content()
        }
    }
}
