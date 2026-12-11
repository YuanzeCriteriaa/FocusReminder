package com.example.focusreminder.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.focusreminder.bookkeeping.ui.BookkeepingScreen
import com.example.focusreminder.calendar.ui.CalendarScreen
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.focus.stats.StatsScreen
import com.example.focusreminder.focus.ui.FocusScreen
import com.example.focusreminder.settings.SettingsScreen

private data class ShellTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val tabs = listOf(
    // v2.9.21：原「专注」更名「监控」，图标=MonitorHeart 监护仪（2026-12-11 渲染图四选一，
    // 用户拍板）；旧时钟图标留给新「专注」空壳页（route focusPlaceholder，不参与三态）。
    ShellTab("focus", "监控", Icons.Outlined.MonitorHeart),
    ShellTab("focusPlaceholder", "专注", Icons.Outlined.Timer),
    ShellTab("bookkeeping", "记账", Icons.Outlined.AccountBalanceWallet),
    ShellTab("calendar", "日历", Icons.Outlined.CalendarMonth),
    ShellTab("stats", "统计", Icons.Outlined.BarChart),
    ShellTab("settings", "设置", Icons.Outlined.Settings)
)

/** tab ↔ 三态页映射；专注空壳与设置不参与三态（设置藏了会进不去）。 */
private fun ShellTab.page(): PageDisplayConfig.Page? = when (route) {
    "focus" -> PageDisplayConfig.Page.MONITOR
    "bookkeeping" -> PageDisplayConfig.Page.BOOKKEEPING
    "calendar" -> PageDisplayConfig.Page.CALENDAR
    "stats" -> PageDisplayConfig.Page.STATS
    else -> null
}

@Composable
fun FocusBookShell(startRoute: String = "focus") {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // v2.9.21：三态页隐藏时只抽底栏 tab；NavHost destination 全保留，
    // 外部跳转（通知/小组件）与空壳页「去监控」照常直达（残留入口全不藏）。
    val pageStates by PageDisplayConfig.states.collectAsState()

    LaunchedEffect(Unit) {
        ShellNavigation.requestedRoute.collect { route ->
            if (route != null) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
                ShellNavigation.consume()
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val page = tab.page()
                    if (page != null && pageStates.isHidden(page)) return@forEach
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
            startDestination = startRoute,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("focus") {
                FocusScreen()
            }
            composable("focusPlaceholder") {
                FocusPlaceholderScreen(
                    onGoToMonitor = {
                        navController.navigate("focus") {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable("bookkeeping") {
                BookkeepingScreen()
            }
            composable("calendar") {
                CalendarScreen()
            }
            composable("stats") {
                StatsScreen()
            }
            composable("settings") {
                SettingsScreen()
            }
        }
    }
}
