package com.example.focusreminder.focustimer.ui

import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** AI 提案④（方案 B：预填跳转）的建议动作意图，均不自动开表。 */
enum class FocusPrepareIntent {
    START_FOCUS,
    SCOUT,
    RESERVE
}

/**
 * 专注页外部预填草稿请求（v2.17.0）：
 * 仅修改本次草稿与视图/自由计时参数，绝不自动启动计时，也不静默覆写专注链的持久化默认配置。
 */
data class FocusTimerPrefillRequest(
    val track: TimerTrack? = null,
    val intent: FocusPrepareIntent = FocusPrepareIntent.START_FOCUS,
    val checkinGoalId: Long? = null,
    val freeNoCheckin: Boolean? = null,
    val freeMode: TimerMode? = null,
    val focusMinutes: Int? = null,
    val label: String? = null,
    val linkedItem: FocusLinkedItem? = null
)

/**
 * 专注页外部预填导航单例（仿 BookkeepingNavigation / CalendarNavigation）。
 */
object FocusTimerNavigation {
    private val _prefillRequest = MutableStateFlow<FocusTimerPrefillRequest?>(null)
    val prefillRequest: StateFlow<FocusTimerPrefillRequest?> = _prefillRequest.asStateFlow()

    fun requestPrefill(request: FocusTimerPrefillRequest) {
        _prefillRequest.value = request
    }

    fun consume() {
        _prefillRequest.value = null
    }
}
