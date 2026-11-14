package com.example.focusreminder.bookkeeping.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 记账页外部预填请求单例（仿 CalendarNavigation）。
 * 桌面小组件 B 卡分类按钮 → ComposeShellActivity 解析
 * prefill_category_id extra → requestPrefill → BookkeepingScreen 消费后
 * 打开「记一笔」弹窗并预填分类。
 */
object BookkeepingNavigation {
    private val _prefillCategoryId = MutableStateFlow<Long?>(null)
    val prefillCategoryId: StateFlow<Long?> = _prefillCategoryId.asStateFlow()

    fun requestPrefill(categoryId: Long?) {
        _prefillCategoryId.value = categoryId
    }

    fun consume() {
        _prefillCategoryId.value = null
    }
}
