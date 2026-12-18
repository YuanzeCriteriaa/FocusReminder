package com.example.focusreminder.bookkeeping.ui

import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 记账页外部导航与预填请求单例（仿 CalendarNavigation）。
 * - 桌面小组件 B 卡分类按钮：requestPrefill → 打开「记一笔」弹窗并预填分类；
 * - AI 助手锁灰卡「去查看 ›」：requestMonth → 切换到目标账单所在月份。
 */
object BookkeepingNavigation {
    private val _prefillCategoryId = MutableStateFlow<Long?>(null)
    val prefillCategoryId: StateFlow<Long?> = _prefillCategoryId.asStateFlow()

    private val _requestedMonth = MutableStateFlow<YearMonth?>(null)
    val requestedMonth: StateFlow<YearMonth?> = _requestedMonth.asStateFlow()

    fun requestPrefill(categoryId: Long?) {
        _prefillCategoryId.value = categoryId
    }

    fun consume() {
        _prefillCategoryId.value = null
    }

    fun requestMonth(month: YearMonth?) {
        _requestedMonth.value = month
    }

    fun consumeMonth() {
        _requestedMonth.value = null
    }
}
