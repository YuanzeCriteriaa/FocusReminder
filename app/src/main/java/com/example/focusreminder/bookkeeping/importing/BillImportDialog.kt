package com.example.focusreminder.bookkeeping.importing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun BillImportDialog(
    viewModel: BillImportViewModel,
    onDismiss: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.recentImports.collectAsStateWithLifecycle()
    var undoBatchId by remember { mutableStateOf<Long?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.load(uri)
    }

    fun close() {
        viewModel.reset()
        onDismiss()
    }

    undoBatchId?.let { batchId ->
        AlertDialog(
            onDismissRequest = { undoBatchId = null },
            title = { Text("撤销这次导入？") },
            text = { Text("该批次新增的流水会被删除，已手动修改的流水也会一并删除。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.undoBatch(batchId)
                    undoBatchId = null
                }) { Text("撤销") }
            },
            dismissButton = {
                TextButton(onClick = { undoBatchId = null }) { Text("取消") }
            }
        )
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 16.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "导入账单",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { close() }) { Text("关闭") }
                }
                HorizontalDivider()

                when (val current = state) {
                    BillImportUiState.Idle -> IdleContent(
                        history = history,
                        onPickFile = { launcher.launch(MIME_TYPES) },
                        onUndo = { undoBatchId = it }
                    )

                    is BillImportUiState.Reading -> LoadingContent(
                        text = "正在解析 ${current.fileName}…"
                    )

                    is BillImportUiState.PasswordRequired -> PasswordContent(
                        state = current,
                        onConfirm = viewModel::retryWithPassword,
                        onPickAgain = {
                            viewModel.reset()
                            launcher.launch(MIME_TYPES)
                        }
                    )

                    is BillImportUiState.Preview -> PreviewContent(
                        preview = current.preview,
                        viewModel = viewModel,
                        onConfirm = viewModel::confirmImport,
                        onCancel = viewModel::reset
                    )

                    BillImportUiState.Importing -> LoadingContent(text = "正在写入流水…")

                    is BillImportUiState.Done -> DoneContent(
                        state = current,
                        viewModel = viewModel,
                        onUndo = { undoBatchId = current.outcome.batchId },
                        onDone = { close() }
                    )

                    is BillImportUiState.Error -> ErrorContent(
                        message = current.message,
                        onRetry = {
                            viewModel.reset()
                            launcher.launch(MIME_TYPES)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun IdleContent(
    history: List<ImportBatchView>,
    onPickFile: () -> Unit,
    onUndo: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "支持微信、支付宝导出的 ZIP、CSV、XLSX 账单。加密 ZIP 会提示输入密码；文件只在本机解析，不会上传。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Button(
                onClick = onPickFile,
                modifier = Modifier.fillMaxWidth()
            ) { Text("选择账单文件") }
        }
        if (history.isNotEmpty()) {
            item {
                Text(
                    "导入历史",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(history, key = { it.id }) { batch ->
                BatchRow(batch = batch, onUndo = { onUndo(batch.id) })
            }
        } else {
            item {
                Text(
                    "还没有导入记录。首次导入同一文件会自动去重。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BatchRow(batch: ImportBatchView, onUndo: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    batch.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (batch.undone) {
                    Text(
                        "已撤销",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    TextButton(onClick = onUndo) { Text("撤销") }
                }
            }
            Text(
                "${sourceLabel(batch.source)} · 新增 ${batch.insertedCount} · 重复 ${batch.duplicateCount}" +
                    " · 跳过 ${batch.skippedCount} · 无效 ${batch.invalidCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                formatEpoch(batch.importedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PasswordContent(
    state: BillImportUiState.PasswordRequired,
    onConfirm: (String) -> Unit,
    onPickAgain: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var emptyError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("加密压缩包", style = MaterialTheme.typography.titleLarge)
        Text(
            "文件「${state.fileName}」已加密。请输入导出微信/支付宝账单时设置的密码。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                emptyError = false
            },
            label = { Text("ZIP 密码") },
            singleLine = true,
            isError = state.wrongPassword || emptyError,
            supportingText = when {
                state.wrongPassword -> {
                    { Text("密码不正确，请重试") }
                }

                emptyError -> {
                    { Text("请输入密码") }
                }

                else -> null
            },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                if (password.isBlank()) emptyError = true else onConfirm(password)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("解密并预览") }
        TextButton(onClick = onPickAgain, modifier = Modifier.fillMaxWidth()) {
            Text("重新选择文件")
        }
        Text(
            "密码只用于本次解压，不会保存。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PreviewContent(
    preview: ImportPreview,
    viewModel: BillImportViewModel,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val expense = preview.newRows.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }
    val income = preview.newRows.filter { it.type == "INCOME" }.sumOf { it.amountCents }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${sourceLabel(preview.result.source.name)} · ${preview.result.fileName}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "新增 ${preview.newRows.size} 笔 · 重复 ${preview.duplicateCount} 笔" +
                                " · 跳过 ${preview.result.skippedCount} 笔" +
                                " · 无效 ${preview.result.invalidCount} 笔",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "支出 ¥${viewModel.formatMoney(expense)} · " +
                                "收入 ¥${viewModel.formatMoney(income)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (preview.newRows.isNotEmpty()) {
                item {
                    Text(
                        "前 ${minOf(20, preview.newRows.size)} 笔预览",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(preview.newRows.take(20)) { row ->
                    PreviewRow(row = row, viewModel = viewModel)
                }
            } else {
                item {
                    Text(
                        "没有新流水，可能全部是重复记录。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            if (preview.result.issues.isNotEmpty()) {
                item {
                    Text(
                        "无效行（${preview.result.invalidCount}）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(preview.result.issues.take(5)) { issue ->
                    Text(
                        "第 ${issue.lineNumber} 行：${issue.reason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (preview.result.skippedSamples.isNotEmpty()) {
                item {
                    Text(
                        "跳过的记录（${preview.result.skippedCount}）",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(preview.result.skippedSamples.take(5)) { sample ->
                    Text(
                        "第 ${sample.lineNumber} 行：${sample.reason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("重新选择")
            }
            Button(
                onClick = onConfirm,
                enabled = preview.newRows.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { Text("确认导入") }
        }
    }
}

@Composable
private fun PreviewRow(row: ParsedBillRow, viewModel: BillImportViewModel) {
    val isExpense = row.type == "EXPENSE"
    val color = if (isExpense) Color(0xFFE53935) else Color(0xFF2E7D32)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.merchant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(viewModel.formatDateTime(row.occurredAt))
                    append(" · ")
                    append(row.categoryName ?: "未分类")
                    row.description?.takeIf { it.isNotBlank() }?.let {
                        append(" · ")
                        append(it)
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            (if (isExpense) "-" else "+") + "¥" + viewModel.formatMoney(row.amountCents),
            style = MaterialTheme.typography.titleSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun DoneContent(
    state: BillImportUiState.Done,
    viewModel: BillImportViewModel,
    onUndo: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (state.undone) "已撤销本次导入" else "导入完成",
            style = MaterialTheme.typography.titleLarge
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("新增 ${state.outcome.insertedCount} 笔")
                Text("重复 ${state.outcome.duplicateCount} 笔")
                Text("跳过 ${state.outcome.skippedCount} 笔")
                Text("无效 ${state.outcome.invalidCount} 笔")
                Text(
                    "支出 ¥${viewModel.formatMoney(state.outcome.expenseCents)} · " +
                        "收入 ¥${viewModel.formatMoney(state.outcome.incomeCents)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (!state.undone && state.outcome.insertedCount > 0) {
            TextButton(
                onClick = onUndo,
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                    contentColor = Color(0xFFE53935)
                )
            ) { Text("撤销本次导入") }
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("完成") }
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("导入失败", style = MaterialTheme.typography.titleLarge)
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text("重新选择文件")
        }
    }
}

@Composable
private fun LoadingContent(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(Modifier.size(40.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun sourceLabel(source: String): String = when (source) {
    "WECHAT" -> "微信"
    "ALIPAY" -> "支付宝"
    else -> "未知来源"
}

private fun formatEpoch(epochMillis: Long): String =
    java.time.Instant.ofEpochMilli(epochMillis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(
            java.time.format.DateTimeFormatter.ofPattern(
                "yyyy-MM-dd HH:mm",
                java.util.Locale.getDefault()
            )
        )

private val MIME_TYPES = arrayOf(
    "application/zip",
    "text/csv",
    "text/comma-separated-values",
    "text/plain",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "application/octet-stream",
    "*/*"
)
