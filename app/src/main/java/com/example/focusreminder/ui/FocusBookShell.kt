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
import androidx.compose.runtime.remember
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
    val icon: ImageVector,
    /** 参与三态与排序的页面；设置页为 null（不参与，恒排底栏最后）。 */
    val page: PageDisplayConfig.Page? = null
)

private val tabs = listOf(
    // v2.9.21：原「专注」更名「监控」，图标=MonitorHeart 监护仪（2026-12-11 渲染图四选一，
    // 用户拍板）；旧时钟图标留给新「专注」空壳页（v2.9.22 起参与三态与排序）。
    ShellTab("focus", "监控", Icons.Outlined.MonitorHeart, PageDisplayConfig.Page.MONITOR),
    ShellTab("focusPlaceholder", "专注", Icons.Outlined.Timer, PageDisplayConfig.Page.FOCUS),
    ShellTab("bookkeeping", "记账", Icons.Outlined.AccountBalanceWallet, PageDisplayConfig.Page.BOOKKEEPING),
    ShellTab("calendar", "日历", Icons.Outlined.CalendarMonth, PageDisplayConfig.Page.CALENDAR),
    ShellTab("stats", "统计", Icons.Outlined.BarChart, PageDisplayConfig.Page.STATS),
    ShellTab("settings", "设置", Icons.Outlined.Settings)
)

@Composable
fun FocusBookShell(startRoute: String = "focus") {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // v2.9.21/22：三态隐藏只抽底栏 tab、order 决定五页顺序（设置恒最后）；
    // NavHost destination 全保留，外部跳转（通知/小组件）与空壳页「去监控」照常直达。
    val pageStates by PageDisplayConfig.states.collectAsState()
    val visibleTabs = remember(pageStates) {
        val sorted = tabs.filter { it.page != null }
            .sortedBy { pageStates.effectiveOrder().indexOf(it.page) }
        sorted + tabs.filter { it.page == null }
    }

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
                visibleTabs.forEach { tab ->
                    val page = tab.page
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
