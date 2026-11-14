package com.example.focusreminder.widget

import java.util.Locale

/**
 * D 今日摘要卡（2×2）纯函数层：模型与文案，不依赖 Android，可单测。
 *
 * 口径：上块=今日支出（EXPENSE 金额+笔数，同 DailySummaryWorker）；
 * 下块=今日专注（FocusStatsRepository.loadStats 单日）+ 手机屏幕使用时间
 * （UsageStatsManager 全应用前台合计，未授权为 null → 显示 --）。
 */

data class SummaryCardModel(
    val expenseText: String, // "¥42.50 · 6笔"
    val focusText: String,   // "专注 1小时25分 · 4次"
    val screenText: String,  // "屏幕 3小时10分" / "屏幕 --"
)

object SummaryCardLogic {

    /** 金额：¥ + 两位小数（对齐 BookkeepingViewModel.formatMoney 的口径）。 */
    fun formatMoney(cents: Long): String =
        String.format(Locale.getDefault(), "%.2f", cents / 100.0)

    /**
     * 时长紧凑文案（无空格，2×2 卡空间紧）：1小时25分 / 1小时 / 25分 / 0分。
     * 分档对齐 FocusStatsViewModel.formatDuration（小时内含分钟，不足 1 分钟归 0）。
     */
    fun formatDuration(millis: Long): String {
        val totalMinutes = (millis / 60_000L).coerceAtLeast(0)
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return when {
            h > 0 && m > 0 -> "${h}小时${m}分"
            h > 0 -> "${h}小时"
            else -> "${m}分"
        }
    }

    fun build(
        expenseCents: Long,
        expenseCount: Int,
        focusMillis: Long,
        focusCount: Int,
        screenMillis: Long?, // null = 无使用情况访问权限 / 系统无数据
    ): SummaryCardModel = SummaryCardModel(
        expenseText = "¥${formatMoney(expenseCents)} · ${expenseCount}笔",
        focusText = "专注 ${formatDuration(focusMillis)} · ${focusCount}次",
        screenText = "屏幕 " + (screenMillis?.let(::formatDuration) ?: "--"),
    )
}
