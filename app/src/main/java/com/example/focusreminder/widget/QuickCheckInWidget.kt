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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as DayNightColorProvider
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 整卡/按钮跳转：open_route 决定落点，prefill_category_id 预填记一笔分类。 */
private val OpenRouteParam = ActionParameters.Key<String>("open_route")
private val PrefillCategoryParam = ActionParameters.Key<String>("prefill_category_id")

private val MutedColor = DayNightColorProvider(day = Color(0x8A000000), night = Color(0x8AFFFFFF))
private val SlotBackground = DayNightColorProvider(day = Color(0x14000000), night = Color(0x14FFFFFF))

/** B 卡渲染数据：预设名 + 监控状态 + 已配置分类（按配置顺序）。 */
private data class QuickCheckInData(
    val presetName: String?,
    val monitoring: Boolean,
    val categories: List<Pair<Long, String>>
) {
    companion object {
        suspend fun load(context: Context): QuickCheckInData {
            val app = context.applicationContext as? FocusBookApplication
            val config = QuickCheckInConfig.load(context)
            var presetName: String? = null
            if (app != null) {
                runCatching {
                    val manager = app.container.focusPresetManager
                    manager.ensureInitialized()
                    val state = manager.state.value
                    val preset = if (config.presetId.isEmpty()) {
                        state.activePreset
                    } else {
                        state.presets.firstOrNull { it.id == config.presetId } ?: state.activePreset
                    }
                    presetName = preset?.name
                }
            }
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
            return QuickCheckInData(
                presetName = presetName,
                monitoring = MonitorState(context).enabled,
                categories = categories
            )
        }
    }
}

/**
 * B 快捷打卡卡（2×2）：状态展示 + 跳转入口。
 *
 * 遵守 v2.9.6 血泪约束（HANDOFF）：
 * 1. 无「点击后卡片画面要变」的交互——分类按钮直达 APP 预填弹窗（跳转入口），
 *    专注按钮反馈走通知；卡片不依赖 RemoteViews 重绘做反馈；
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
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "快捷打卡",
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlanceTheme.colors.onBackground
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = if (data.monitoring) "监控中" else "时账",
                style = TextStyle(fontSize = 10.sp, color = MutedColor)
            )
        }
        FocusButton(data)
        Spacer(modifier = GlanceModifier.height(6.dp))
        // defaultWeight 只能在 Row/Column 作用域内取值，网格占位高度在调用处给出
        CategoryGrid(data, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
    }
}

@Composable
private fun FocusButton(data: QuickCheckInData) {
    val label = buildString {
        append("▶ 开始专注")
        data.presetName?.let { append(" · ").append(it) }
    }
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(34.dp)
            .background(GlanceTheme.colors.primary)
            .cornerRadius(10.dp)
            .clickable(actionSendBroadcast(WidgetFocusReceiver.startIntent())),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = GlanceTheme.colors.onPrimary
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun CategoryGrid(data: QuickCheckInData, modifier: GlanceModifier) {
    Column(modifier = modifier) {
        val slots = data.categories + List(QuickCheckInConfig.MAX_CATEGORIES - data.categories.size) { null }
        listOf(slots.take(2), slots.drop(2)).forEachIndexed { rowIndex, rowSlots ->
            Row(modifier = GlanceModifier.defaultWeight().padding(top = if (rowIndex == 0) 0.dp else 6.dp)) {
                rowSlots.forEachIndexed { colIndex, slot ->
                    Box(modifier = GlanceModifier.defaultWeight().then(if (colIndex == 0) GlanceModifier else GlanceModifier.padding(start = 6.dp))) {
                        CategorySlot(slot)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySlot(slot: Pair<Long, String>?) {
    if (slot == null) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(SlotBackground)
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
                style = TextStyle(fontSize = 10.sp, color = MutedColor),
                maxLines = 1
            )
        }
        return
    }
    val (categoryId, name) = slot
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.secondary)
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
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = GlanceTheme.colors.onSecondary
            ),
            maxLines = 1
        )
    }
}
