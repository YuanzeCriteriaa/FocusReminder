package com.example.focusreminder.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.ai.AiAssistantNavigation
import com.example.focusreminder.ai.AiBackgroundCompletionEvent
import com.example.focusreminder.ai.AiChatViewModel
import com.example.focusreminder.ai.AiFullScreenChat
import com.example.focusreminder.bookkeeping.ui.BookkeepingScreen
import com.example.focusreminder.calendar.ui.CalendarScreen
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.focus.stats.StatsScreen
import com.example.focusreminder.focus.ui.FocusScreen
import com.example.focusreminder.settings.SettingsScreen
import kotlinx.coroutines.delay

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

    val context = LocalContext.current
    val aiSessionRepository = remember(context) {
        (context.applicationContext as FocusBookApplication).container.aiSessionRepository
    }
    val aiChatViewModel: AiChatViewModel = viewModel()
    val activeAiRequest by AiAssistantNavigation.activeRequest.collectAsStateWithLifecycle()

    // 12A：后台流式生成完成/失败后的主页顶部提示条（展示 5 秒自动收起，点击直达 sessionId）
    var bannerEvent by remember { mutableStateOf<AiBackgroundCompletionEvent?>(null) }

    LaunchedEffect(aiSessionRepository) {
        aiSessionRepository.backgroundCompletionEvents.collect { event ->
            bannerEvent = event
        }
    }

    LaunchedEffect(bannerEvent?.timestampMillis) {
        val current = bannerEvent ?: return@LaunchedEffect
        delay(5_000L)
        if (bannerEvent?.timestampMillis == current.timestampMillis) {
            bannerEvent = null
        }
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

    Box(modifier = Modifier.fillMaxSize()) {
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

        // 12A 主页顶部 5 秒后台完成横幅（正常主题色，报错变红，点横幅直达 sessionId）
        AnimatedVisibility(
            visible = bannerEvent != null && activeAiRequest == null,
            enter = slideInVertically(tween(240)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            bannerEvent?.let { evt ->
                AiBackgroundCompletionBanner(
                    event = evt,
                    onClick = {
                        bannerEvent = null
                        AiAssistantNavigation.openExistingSession(evt.sessionId)
                    }
                )
            }
        }

        // 1A 底部上推进入独立 AI 助手全屏对话页（退出不掐断后台流式生成）
        AnimatedVisibility(
            visible = activeAiRequest != null,
            enter = slideInVertically(animationSpec = tween(260)) { fullHeight -> fullHeight },
            exit = slideOutVertically(animationSpec = tween(220)) { fullHeight -> fullHeight },
            modifier = Modifier.fillMaxSize()
        ) {
            activeAiRequest?.let { req ->
                AiFullScreenChat(
                    request = req,
                    viewModel = aiChatViewModel,
                    onClose = { AiAssistantNavigation.close() }
                )
            }
        }
    }
}

@Composable
private fun AiBackgroundCompletionBanner(
    event: AiBackgroundCompletionEvent,
    onClick: () -> Unit
) {
    val containerColor = if (event.isSuccess) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (event.isSuccess) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (event.isSuccess) Icons.Outlined.AutoAwesome else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (event.isSuccess) "AI 回复已完成 · ${event.sessionTitle}" else "AI 生成失败",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = event.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "查看对话",
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
