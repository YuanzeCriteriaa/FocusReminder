package com.example.focusreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.focusreminder.focus.ui.FocusScreen

private data class ShellTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val tabs = listOf(
    ShellTab("focus", "专注", Icons.Outlined.Timer),
    ShellTab("bookkeeping", "记账", Icons.Outlined.AccountBalanceWallet),
    ShellTab("calendar", "日历", Icons.Outlined.CalendarMonth),
    ShellTab("stats", "统计", Icons.Outlined.BarChart),
    ShellTab("settings", "设置", Icons.Outlined.Settings)
)

@Composable
fun FocusBookShell() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val selected = currentDestination
                        ?.hierarchy
                        ?.any { it.route == tab.route } == true

                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "focus",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("focus") {
                FocusScreen()
            }
            composable("bookkeeping") {
                PlaceholderScreen(
                    title = "记账",
                    body = "阶段 3 开始实现：账户、分类、手动流水、预算与报表。"
                )
            }
            composable("calendar") {
                PlaceholderScreen(
                    title = "日历",
                    body = "日历模块已确认方案，将在记账核心之后接入：事件、截止任务、日/周/月视图与提醒。"
                )
            }
            composable("stats") {
                PlaceholderScreen(
                    title = "统计",
                    body = "阶段 2 开始实现：专注趋势、应用排行、时段热力图与会话明细。"
                )
            }
            composable("settings") {
                PlaceholderScreen(
                    title = "设置",
                    body = "阶段 5 完善：权限、通知、备份、诊断与关于。"
                )
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider()
        Text(
            text = "FocusBook 2.0.0 · 阶段 1",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
