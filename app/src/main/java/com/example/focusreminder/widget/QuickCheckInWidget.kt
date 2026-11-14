package com.example.focusreminder.widget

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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 整卡/按钮跳转：open_route 决定落点，prefill_category_id 预填记一笔分类。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")
private val PrefillCategoryParam = ActionParameters.Key<String>("prefill_category_id")

/** 四格按位置配色（蓝/绿/橙/紫，与分类无关）：日间浅色底、夜间深色底。 */
private val SlotColors = listOf(
    DayNightColorProvider(day = Color(0xFFDCE8FB), night = Color(0xFF2A3B52)), // 蓝
    DayNightColorProvider(day = Color(0xFFD6EFDD), night = Color(0xFF244032)), // 绿
    DayNightColorProvider(day = Color(0xFFFAE8D3), night = Color(0xFF4A3826)), // 橙
    DayNightColorProvider(day = Color(0xFFE8DEF8), night = Color(0xFF39304F))  // 紫
)

/** 格内文字/空槽提示：与四色底均保持对比。 */
private val OnSlotColor = DayNightColorProvider(day = Color(0xE6000000), night = Color(0xE6FFFFFF))

/** B 卡渲染数据：已配置分类（按配置顺序）。 */
private data class QuickCheckInData(
    val categories: List<Pair<Long, String>>
) {
    companion object {
        suspend fun load(context: Context): QuickCheckInData {
            val app = context.applicationContext as? FocusBookApplication
            val config = QuickCheckInConfig.load(context)
            val names = if (app != null) {
                runCatching {
                    app.container.bookkeepingRepository.loadCategories()
                        .filter { !it.archived && it.kind == "EXPENSE" }
                        .associate { it.id to it.name }
                }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            val categories = config.categoryIds.mapNotNull { id ->
                names[id]?.let { id to it }
            }
            return QuickCheckInData(categories = categories)
        }
    }
}

/**
 * B 快捷打卡卡（2×2）：纯快捷记账入口。
 *
 * 遵守 v2.9.6(A) 血泪约束（HANDOFF）：
 * 1. 无「点击后卡片画面要变」的交互——分类按钮直达 APP 预填弹窗（跳转入口），
 *    卡片不依赖 RemoteViews 重绘做反馈；
 * 2. 所有按钮命中区 ≥48×28dp；
 * 3. provideGlance 全程持 renderMutex。
 */
class QuickCheckInWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = renderMutex.withLock {
        val data = QuickCheckInData.load(context)
        provideContent {
            GlanceTheme {
                QuickCheckInContent(data)
            }
        }
    }

    companion object {
        /** 渲染串行锁：系统重渲染与广播触发渲染并发时，最后推送=最新请求。 */
        internal val renderMutex = Mutex()
    }
}

class QuickCheckInReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCheckInWidget()
}

@Composable
private fun QuickCheckInContent(data: QuickCheckInData) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        // 标题居中，与下方对称网格呼应
        Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = "快捷记账",
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlanceTheme.colors.onBackground
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        // defaultWeight 只能在 Row/Column 作用域内取值，网格占位高度在调用处给出
        CategoryGrid(data, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
    }
}

@Composable
private fun CategoryGrid(data: QuickCheckInData, modifier: GlanceModifier) {
    Column(modifier = modifier) {
        val slots = data.categories + List(QuickCheckInConfig.MAX_CATEGORIES - data.categories.size) { null }
        listOf(slots.take(2), slots.drop(2)).forEachIndexed { rowIndex, rowSlots ->
            // Row 必须显式 fillMaxWidth：Glance(Flexbox) 里行宽默认收缩成内容宽，
            // 否则按钮横向被压成细长条（v2.9.6(B) 真机实测）
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    // 行间 6dp 由两行各担 3dp，保证上下两行格高一致
                    .padding(top = if (rowIndex == 0) 0.dp else 3.dp, bottom = if (rowIndex == 0) 3.dp else 0.dp)
            ) {
                rowSlots.forEachIndexed { colIndex, slot ->
                    val index = rowIndex * 2 + colIndex
                    // 零基准+flexGrow：宽度设 0 后由 defaultWeight 均分剩余空间，
                    // 分配与文字长短无关（match_parent 不收缩会挤出屏幕，wrap 基准会随文字不等宽）
                    Box(
                        modifier = GlanceModifier
                            .width(0.dp)
                            .defaultWeight()
                            .padding(start = if (colIndex == 0) 0.dp else 3.dp, end = if (colIndex == 0) 3.dp else 0.dp)
                    ) {
                        CategorySlot(slot, index)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySlot(slot: Pair<Long, String>?, index: Int) {
    if (slot == null) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(SlotColors[index])
                .cornerRadius(8.dp)
                .clickable(
                    actionStartActivity<ComposeShellActivity>(
                        actionParametersOf(OpenRouteParam to "settings")
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "去设置添加",
                style = TextStyle(fontSize = 11.sp, color = OnSlotColor),
                maxLines = 1
            )
        }
        return
    }
    val (categoryId, name) = slot
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(SlotColors[index])
            .cornerRadius(8.dp)
            .clickable(
                actionStartActivity<ComposeShellActivity>(
                    actionParametersOf(
                        OpenRouteParam to "bookkeeping",
                        PrefillCategoryParam to categoryId.toString()
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = OnSlotColor
            ),
            maxLines = 1
        )
    }
}
