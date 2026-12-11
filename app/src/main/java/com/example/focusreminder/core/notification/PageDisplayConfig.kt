package com.example.focusreminder.core.notification

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 页面三态（v2.9.21）：显示 / 隐藏 / 隐藏·静默。
 * - [State.NORMAL]：底栏显示，功能正常。
 * - [State.HIDDEN]：只把底栏 tab 抽走，通知/提醒/强执行照常（残留入口照旧）。
 * - [State.MUTED]：在隐藏基础上暂停该页打扰类行为（通知、提醒、强执行）；
 *   统计采集等静默行为照跑，数据一律不删，恢复即回。
 * 设置页不参与三态（防止把设置藏进去后无法恢复）。
 *
 * 后台组件请走 [load]/[isDisturbancePaused]（每次直读 prefs，进程被杀重建也能读到）；
 * UI 订阅 [states] Flow 即时刷新底栏。
 */
object PageDisplayConfig {

    enum class Page { MONITOR, BOOKKEEPING, CALENDAR, STATS }

    enum class State { NORMAL, HIDDEN, MUTED }

    data class Config(val states: Map<Page, State> = emptyMap()) {
        fun stateOf(page: Page): State = states[page] ?: State.NORMAL

        /** 底栏是否抽走该页 tab（HIDDEN 与 MUTED 都算隐藏）。 */
        fun isHidden(page: Page): Boolean = stateOf(page) != State.NORMAL

        /** 该页打扰类行为是否暂停（仅 MUTED）。 */
        fun isDisturbancePaused(page: Page): Boolean = stateOf(page) == State.MUTED
    }

    private val flow = MutableStateFlow(Config())

    /** UI 订阅用；进程内缓存，[load]/[save] 时刷新。 */
    val states: StateFlow<Config> get() = flow

    fun load(context: Context): Config {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return Config().also { flow.value = it }
        val decoded: Map<Page, State>? = runCatching {
            gson.fromJson<Map<Page, State>>(raw, type)
        }.getOrNull()
        val config = Config(decoded.orEmpty().filterKeys { it in Page.entries }.filterValues { it in State.entries })
        flow.value = config
        return config
    }

    fun save(context: Context, config: Config) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, gson.toJson(config.states)).apply()
        flow.value = config
    }

    /** 后台闸门便捷入口：该页打扰类是否暂停。 */
    fun isDisturbancePaused(context: Context, page: Page): Boolean =
        load(context).isDisturbancePaused(page)

    private const val PREFS = "page_display"
    private const val KEY = "states"
    private val gson = Gson()
    private val type = object : TypeToken<Map<Page, State>>() {}.type
}
