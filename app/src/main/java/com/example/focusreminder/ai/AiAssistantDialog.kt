package com.example.focusreminder.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.core.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantDialog(
    activeTab: AiContextTab,
    onDismiss: () -> Unit,
    onNavigateRoute: (String) -> Unit,
    onOpenImagePicker: (() -> Unit)? = null,
    attachedImageLabel: String? = null,
    attachedImageDataUri: String? = null,
    onClearImageAttachment: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val container = remember(context) { AppContainer(context) }
    val configStore = remember(context) { AiConfigStore(context) }

    var inputText by remember { mutableStateOf("") }
    var clipboardSuggestion by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var assistantNote by remember { mutableStateOf<String?>(null) }
    val proposals = remember { mutableStateListOf<AiProposalItem>() }
    val appliedIndices = remember { mutableStateListOf<Int>() }
    val followUpChips = remember { mutableStateListOf<String>() }
    var navigationTarget by remember { mutableStateOf<AiNavigationTarget?>(null) }

    LaunchedEffect(Unit) {
        val clipText = runCatching {
            clipboardManager.getText()?.text?.trim().orEmpty()
        }.getOrDefault("")
        clipboardSuggestion = if (clipText.isNotEmpty() && clipText.length <= 400) {
            clipText
        } else {
            null
        }
    }

    val executor = remember(container, onNavigateRoute) {
        AiProposalExecutor(
            onCreateTransaction = { type, amountCents, occurredAt, accountId, categoryId, merchant, note ->
                container.bookkeepingRepository.addManualTransaction(
                    type = type,
                    amountCents = amountCents,
                    occurredAt = occurredAt,
                    accountId = accountId,
                    categoryId = categoryId,
                    merchant = merchant,
                    note = note
                )
            },
            onUpdateTransaction = { id, type, amountCents, occurredAt, accountId, toAccountId, categoryId, merchant, note ->
                container.bookkeepingRepository.updateTransaction(
                    id = id,
                    type = type,
                    amountCents = amountCents,
                    occurredAt = occurredAt,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    categoryId = categoryId,
                    merchant = merchant,
                    note = note
                )
            },
            onLoadTransactionById = { id ->
                val now = System.currentTimeMillis()
                container.bookkeepingRepository
                    .loadTransactions(now - 90L * 24L * 3600_000L, now + 24L * 3600_000L)
                    .firstOrNull { it.id == id }
            },
            onSaveEvent = { input -> container.calendarRepository.saveEvent(input) },
            onLoadEventById = { id -> container.calendarRepository.loadEvent(id) },
            onCreateTodo = { td -> container.todoRepository.save(td) },
            onLoadAccounts = { container.bookkeepingRepository.loadAccounts() },
            onLoadCategories = { container.bookkeepingRepository.loadCategories() },
            onNavigateAllowedRoute = { route ->
                onDismiss()
                onNavigateRoute(route)
            }
        )
    }

    fun sendQuery(queryText: String) {
        val cleanQuery = queryText.trim()
        if (cleanQuery.isEmpty() && attachedImageDataUri.isNullOrBlank()) {
            errorMessage = "先写一句想记的事、想改的记录，或点一下生活建议吧"
            return
        }
        isLoading = true
        errorMessage = null
        statusMessage = null
        scope.launch {
            val now = System.currentTimeMillis()
            val cfg = withContext(Dispatchers.IO) { configStore.loadConfig() }
            val snapshot = withContext(Dispatchers.IO) {
                val txList = runCatching {
                    container.bookkeepingRepository.loadTransactions(
                        now - 30L * 24L * 3600_000L,
                        now + 24L * 3600_000L
                    )
                }.getOrDefault(emptyList())
                val evList = runCatching {
                    container.calendarRepository.allEvents()
                }.getOrDefault(emptyList())
                val tdList = runCatching {
                    container.todoRepository.loadAll()
                }.getOrDefault(emptyList())
                val zone = ZoneId.systemDefault()
                val endDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val startDay = endDay.minusDays(6)
                val rules = runCatching { container.focusRuleRepository.currentRules() }.getOrDefault(emptyList())
                val focusStats = runCatching {
                    container.focusStatsRepository.loadStats(startDay, endDay, rules)
                }.getOrNull()
                val focusSummary = focusStats?.let {
                    "${it.sessionCount}段，累计${it.totalMillis / 60_000L}分钟"
                }.orEmpty()
                ContextSnapshotBuilder.build(
                    activeTab = activeTab,
                    nowMillis = now,
                    recentLimit = ContextSnapshotBuilder.DEFAULT_RECENT_LIMIT,
                    transactions = txList,
                    events = evList,
                    todos = tdList,
                    focusSummary = focusSummary
                )
            }
            val sysPrompt = AiPromptBuilder.buildSystemPrompt(cfg, snapshot)
            val userMsg = AiPromptBuilder.buildUserMessage(cleanQuery, !attachedImageDataUri.isNullOrBlank())
            val result = withContext(Dispatchers.IO) {
                OpenAiCompatibleClient().chat(
                    config = cfg,
                    systemPrompt = sysPrompt,
                    userMessage = userMsg,
                    imageBase64DataUri = attachedImageDataUri
                )
            }
            isLoading = false
            result.fold(
                onSuccess = { resp ->
                    assistantNote = resp.assistantNote
                    proposals.clear()
                    appliedIndices.clear()
                    proposals.addAll(resp.proposals)
                    followUpChips.clear()
                    followUpChips.addAll(resp.followUpChips)
                    navigationTarget = resp.navigation
                },
                onFailure = { err ->
                    errorMessage = err.message ?: "请求失败，请检查接口配置或网络"
                }
            )
        }
    }

    val hasConfirmCards = proposals.isNotEmpty() || navigationTarget != null

    Dialog(
        onDismissRequest = {
            if (!hasConfirmCards) {
                onDismiss()
            } else {
                statusMessage = "当前有待确认卡片，请点击确认或右上角关闭按钮"
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = !hasConfirmCards,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "生活参谋 · ${activeTab.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "草稿确认后落库 · 关窗即清会话",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }

                clipboardSuggestion?.let { clip ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "剪贴板：${clip.take(48)}${if (clip.length > 48) "…" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    inputText = clip
                                    clipboardSuggestion = null
                                }
                            ) {
                                Text("填入")
                            }
                        }
                    }
                }

                if (!attachedImageLabel.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "已附图片：$attachedImageLabel",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        onClearImageAttachment?.let { clearFn ->
                            TextButton(onClick = clearFn) { Text("移除") }
                        }
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    placeholder = {
                        Text(
                            when (activeTab) {
                                AiContextTab.BOOKKEEPING -> "比如：午饭 18、刚刚那笔改成 20，或问问近 7 天花销"
                                AiContextTab.MONITOR -> "聊聊刚才为什么分心，或让我看看近 7 天高发时段"
                                AiContextTab.CALENDAR -> "比如：明天下午 3 点改期、把写报告拆成 15 分钟小步子"
                                AiContextTab.FOCUS -> "看看现在状态适合短专注还是先休息一下"
                                AiContextTab.STATS -> "帮我总结近 7 天时间与花费趋势"
                                AiContextTab.SETTINGS -> "帮我把习惯偏好精简进 200 字备注"
                            }
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenImagePicker != null) {
                        OutlinedButton(
                            onClick = onOpenImagePicker,
                            enabled = !isLoading
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("选图")
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Button(
                        onClick = { sendQuery(inputText) },
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isLoading) "思考中…" else "发送")
                    }
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                assistantNote?.takeIf { it.isNotBlank() }?.let { note ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                proposals.forEachIndexed { idx, item ->
                    val isApplied = idx in appliedIndices
                    val containerColor = if (item.isSuggestion) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = containerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val actionLabel = if (item.action == AiProposalAction.UPDATE) "修改草案" else "新建草案"
                            val badgeLabel = if (item.isSuggestion) "$actionLabel · 建议" else actionLabel
                            Text(
                                text = "$badgeLabel · ${item.title.ifBlank { item.entityType.name }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium
                            )
                            item.amount?.let { amt ->
                                Text(
                                    text = "金额：${String.format(Locale.US, "%.2f", amt)} ${item.txType.orEmpty()} ${item.categoryName.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (!item.beforeSummary.isNullOrBlank() || !item.afterSummary.isNullOrBlank()) {
                                Text(
                                    text = "变更：${item.beforeSummary.orEmpty()} → ${item.afterSummary.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            item.notes?.takeIf { it.isNotBlank() }?.let { n ->
                                Text(
                                    text = "备注：$n",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    enabled = !isApplied && !isLoading,
                                    onClick = {
                                        isLoading = true
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                executor.applyProposal(item, System.currentTimeMillis())
                                            }
                                            isLoading = false
                                            res.fold(
                                                onSuccess = { doneMsg ->
                                                    appliedIndices.add(idx)
                                                    statusMessage = doneMsg
                                                },
                                                onFailure = { e ->
                                                    errorMessage = e.message ?: "执行失败"
                                                }
                                            )
                                        }
                                    }
                                ) {
                                    Text(if (isApplied) "已确认" else "确认执行")
                                }
                            }
                        }
                    }
                }

                navigationTarget?.let { nav ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "建议前往：${nav.label.ifBlank { nav.route }}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { executor.navigateIfAllowed(nav) }
                            ) {
                                Text("去看看")
                            }
                        }
                    }
                }

                if (followUpChips.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        followUpChips.forEach { chip ->
                            OutlinedButton(
                                enabled = !isLoading,
                                onClick = {
                                    inputText = chip
                                    sendQuery(chip)
                                }
                            ) {
                                Text(chip, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
