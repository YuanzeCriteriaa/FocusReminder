package com.example.focusreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.focusreminder.ai.AiAssistantDialog
import com.example.focusreminder.ai.AiContextTab

/**
 * 「专注」空壳占位页（v2.9.21）：原专注功能已整体更名为「监控」（底栏第一格），
 * 本页为新专注功能的规划占位——说明卡 + 「去监控」跳转；底栏沿用原专注的时钟图标。
 */
@Composable
fun FocusPlaceholderScreen(onGoToMonitor: () -> Unit) {
    var showAiDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text("专注", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "全新的专注体验，正在路上",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showAiDialog = true }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "原「专注」已更名为「监控」",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "此前专注页的规则、监控与提醒能力都搬到了「监控」页，" +
                                "数据与设置原样保留；本页将为全新的专注功能预留。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onGoToMonitor, modifier = Modifier.fillMaxWidth()) {
                            Text("去监控")
                        }
                    }
                }
            }
        }

        if (showAiDialog) {
            AiAssistantDialog(
                activeTab = AiContextTab.FOCUS,
                onDismiss = { showAiDialog = false },
                onNavigateRoute = { route -> ShellNavigation.request(route) }
            )
        }
    }
}
