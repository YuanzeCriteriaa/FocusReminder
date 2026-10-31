package com.example.focusreminder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.focusreminder.core.ui.theme.FocusBookTheme
import com.example.focusreminder.ui.FocusBookShell

/**
 * v2 Compose 壳。阶段 0 只用于验证导航与主题；
 * 阶段 1 完成后会替换 MainActivity 成为默认入口。
 */
class ComposeShellActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val route = intent.getStringExtra(EXTRA_ROUTE) ?: "focus"
        setContent {
            FocusBookTheme {
                FocusBookShell(startRoute = route)
            }
        }
    }

    companion object {
        const val EXTRA_ROUTE = "open_route"
    }
}
