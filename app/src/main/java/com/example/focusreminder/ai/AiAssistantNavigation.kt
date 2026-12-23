package com.example.focusreminder.ai

import com.example.focusreminder.bookkeeping.ui.BookkeepingNavigation
import com.example.focusreminder.calendar.ui.CalendarNavigation
import com.example.focusreminder.ui.ShellNavigation
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 全屏 AI 助手页面的打开请求（单实例控制器，仿 ShellNavigation / CalendarNavigation）。
 * - 6B：点各 Tab 顶栏 ✨ 时调用 [openNewSession]，每次新开空白会话（不入库）。
 * - 12A：点主页后台完成横幅时调用 [openExistingSession]，直达目标 sessionId。
 */
data class AiAssistantOverlayRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val sessionId: String? = null,
    val contextModule: AiContextTab? = null,
    val referenceDateIso: String? = null
)

object AiAssistantNavigation {
    private val _activeRequest = MutableStateFlow<AiAssistantOverlayRequest?>(null)
    val activeRequest: StateFlow<AiAssistantOverlayRequest?> = _activeRequest.asStateFlow()

    fun openNewSession(
        contextModule: AiContextTab?,
        referenceDateIso: String? = null
    ) {
        _activeRequest.value = AiAssistantOverlayRequest(
            sessionId = null,
            contextModule = contextModule,
            referenceDateIso = referenceDateIso
        )
    }

    fun openExistingSession(sessionId: String) {
        _activeRequest.value = AiAssistantOverlayRequest(
            sessionId = sessionId,
            contextModule = null,
            referenceDateIso = null
        )
    }

    fun close() {
        _activeRequest.value = null
    }

    /**
     * 10A 锁灰卡右上角「去查看 ›」：回传目标模块与日期，关闭 AI 全屏页并跳转主页对应 Tab。
     */
    fun navigateToDestination(destination: ProposalDestination) {
        val parsedDate = destination.dateIso?.let { iso ->
            runCatching { LocalDate.parse(iso) }.getOrNull()
        }
        when (destination.route) {
            AiContextTab.CALENDAR.route -> {
                if (parsedDate != null) {
                    CalendarNavigation.request(parsedDate)
                }
            }
            AiContextTab.BOOKKEEPING.route -> {
                if (parsedDate != null) {
                    BookkeepingNavigation.requestMonth(YearMonth.from(parsedDate))
                }
            }
            AiContextTab.FOCUS.route -> {
                // 预填请求由 FocusPrepareProposalHandler 在 commit 时写入 FocusTimerNavigation；
                // 此处直接关闭 AI 全屏页并切回专注 Tab。
            }
        }
        close()
        ShellNavigation.request(destination.route)
    }
}
