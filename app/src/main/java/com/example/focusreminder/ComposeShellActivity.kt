package com.example.focusreminder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.focusreminder.calendar.ui.CalendarNavigation
import com.example.focusreminder.core.ui.theme.FocusBookTheme
import com.example.focusreminder.ui.FocusBookShell
import com.example.focusreminder.ui.ShellNavigation
import java.time.LocalDate

/**
 * v2 Compose 壳。阶段 0 只用于验证导航与主题；
 * 阶段 1 完成后会替换 MainActivity 成为默认入口。
 */
class ComposeShellActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val route = handleIntent(intent)
        setContent {
            FocusBookTheme {
                FocusBookShell(startRoute = route)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = handleIntent(intent)
        ShellNavigation.request(route)
    }

    private fun handleIntent(intent: Intent?): String {
        if (intent == null) return "focus"
        val route = intent.getStringExtra(EXTRA_ROUTE) ?: "focus"
        intent.getStringExtra(EXTRA_CALENDAR_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let(CalendarNavigation::request)
        return route
    }

    companion object {
        const val EXTRA_ROUTE = "open_route"
        const val EXTRA_CALENDAR_DATE = "calendar_date"
    }
}
