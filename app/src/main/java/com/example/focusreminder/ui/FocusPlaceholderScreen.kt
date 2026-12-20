package com.example.focusreminder.ui

import androidx.compose.runtime.Composable
import com.example.focusreminder.focustimer.ui.FocusTimerScreen

/**
 * 「专注」Tab 入口（路由 `focusPlaceholder` 保持不变）：
 * v2.15.0 由空壳占位页正式落地为 [FocusTimerScreen]。
 */
@Composable
fun FocusPlaceholderScreen(@Suppress("UNUSED_PARAMETER") onGoToMonitor: () -> Unit) {
    FocusTimerScreen()
}
