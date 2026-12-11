package com.example.focusreminder.core.notification

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 页面三态与底栏排序（v2.9.21/22）：显示 / 隐藏 / 隐藏·静默。
 * - [State.NORMAL]：底栏显示，功能正常。
 * - [State.HIDDEN]：只把底栏 tab 抽走，通知/提醒/强执行照常（残留入口照旧）。
 * - [State.MUTED]：在隐藏基础上暂停该页打扰类行为（通知、提醒、强执行）；
 *   统计采集等静默行为照跑，数据一律不删，恢复即回。专注页暂无打扰源，静默暂为同隐藏。
 * 设置页不参与三态与排序（固定底栏最后，防止把设置藏进去后无法恢复）。
 *
 * 底栏顺序 = [Config.order]（五页可拖动，设置恒最后）。
 *
 * 后台组件请走 [load]/[isDisturbancePaused]（每次直读 prefs，进程被杀重建也能读到）；
 * UI 订阅 [states] Flow 即时刷新底栏显隐与顺序。
 */
object PageDisplayConfig {

    enum class Page { MONITOR, FOCUS, BOOKKEEPING, CALENDAR, STATS }

    enum class State { NORMAL, HIDDEN, MUTED }

    /** 默认底栏顺序（v2.9.21 初版顺序）；设置页不在此列、恒最后。 */
    val DEFAULT_ORDER: List<Page> = listOf(
        Page.MONITOR, Page.FOCUS, Page.BOOKKEEPING, Page.CALENDAR, Page.STATS
    )

    data class Config(
        val states: Map<Page, State> = emptyMap(),
        val order: List<Page> = DEFAULT_ORDER
    ) {
        fun stateOf(page: Page): State = states[page] ?: State.NORMAL

        /** 底栏是否抽走该页 tab（HIDDEN 与 MUTED 都算隐藏）。 */
        fun isHidden(page: Page): Boolean = stateOf(page) != State.NORMAL

        /** 该页打扰类行为是否暂停（仅 MUTED）。 */
        fun isDisturbancePaused(page: Page): Boolean = stateOf(page) == State.MUTED

        /** 归一化顺序：剔未知页、补缺失页（按默认相对次序垫尾）。 */
        fun effectiveOrder(): List<Page> {
            val known = order.filter { it in DEFAULT_ORDER }.distinct()
            return known + DEFAULT_ORDER.filter { it !in known }
        }
    }

    private val flow = MutableStateFlow(Config())

    /** UI 订阅用；进程内缓存，[load]/[save] 时刷新。 */
    val states: StateFlow<Config> get() = flow

    fun load(context: Context): Config {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return Config().also { flow.value = it }
        // v2.9.21(code 47) 存的是纯 states map，v2.9.22 起存整个 Config——两种格式都认。
        val fromConfig = runCatching { gson.fromJson(raw, Config::class.java) }.getOrNull()
        val decoded = if (fromConfig != null && !fromConfig.states.isNullOrEmpty()) {
            fromConfig
        } else {
            val legacy: Map<Page, State>? = runCatching {
                gson.fromJson<Map<Page, State>>(raw, legacyType)
            }.getOrNull()
            Config(states = legacy.orEmpty())
        }
        val config = Config(
            states = decoded.states.orEmpty()
                .filterKeys { it in Page.entries }
                .filterValues { it in State.entries },
            order = decoded.order.orEmpty()
        )
        flow.value = config
        return config
    }

    fun save(context: Context, config: Config) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, gson.toJson(config)).apply()
        flow.value = config
    }

    /** 后台闸门便捷入口：该页打扰类是否暂停。 */
    fun isDisturbancePaused(context: Context, page: Page): Boolean =
        load(context).isDisturbancePaused(page)

    private const val PREFS = "page_display"
    private const val KEY = "states"
    private val gson = Gson()
    private val legacyType = object : com.google.gson.reflect.TypeToken<Map<Page, State>>() {}.type
}
