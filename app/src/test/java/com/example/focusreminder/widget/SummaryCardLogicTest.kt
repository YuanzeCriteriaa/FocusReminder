package com.example.focusreminder.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * D 今日摘要卡纯函数层单测：金额/笔数、时长分档、屏幕空值、零值边界。
 */
class SummaryCardLogicTest {

    @Test
    fun `金额格式化_两位小数与零元`() {
        assertEquals("42.50", SummaryCardLogic.formatMoney(4250L))
        assertEquals("0.00", SummaryCardLogic.formatMoney(0L))
        assertEquals("0.05", SummaryCardLogic.formatMoney(5L))
        assertEquals("1234.57", SummaryCardLogic.formatMoney(123457L))
    }

    @Test
    fun `时长分档_小时分钟_整小时_仅分钟_零`() {
        assertEquals("1小时25分", SummaryCardLogic.formatDuration((85 * 60_000L)))
        assertEquals("2小时", SummaryCardLogic.formatDuration(120 * 60_000L))
        assertEquals("25分", SummaryCardLogic.formatDuration(25 * 60_000L))
        assertEquals("0分", SummaryCardLogic.formatDuration(0L))
        assertEquals("0分", SummaryCardLogic.formatDuration(59_999L)) // 不足 1 分钟归 0
    }

    @Test
    fun `构建_常规数据`() {
        val model = SummaryCardLogic.build(
            expenseCents = 4250, expenseCount = 6,
            focusMillis = 85 * 60_000L, focusCount = 4,
            screenMillis = 190 * 60_000L,
        )
        assertEquals("¥42.50 · 6笔", model.expenseText)
        assertEquals("监控 1小时25分 · 4次", model.focusText)
        assertEquals("屏幕 3小时10分", model.screenText)
    }

    @Test
    fun `构建_屏幕未授权显示双减号`() {
        val model = SummaryCardLogic.build(
            expenseCents = 0, expenseCount = 0,
            focusMillis = 0, focusCount = 0,
            screenMillis = null,
        )
        assertEquals("¥0.00 · 0笔", model.expenseText)
        assertEquals("监控 0分 · 0次", model.focusText)
        assertEquals("屏幕 --", model.screenText)
    }
}
