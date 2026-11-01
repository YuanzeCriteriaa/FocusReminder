package com.example.focusreminder.bookkeeping.ocr

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.bookkeeping.importing.BillParser

@Composable
fun OcrImportDialog(
    viewModel: OcrViewModel,
    onDismiss: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val result = state.result

    var amountText by remember(result) {
        mutableStateOf(result?.let { if (it.amountCents > 0) money(it.amountCents) else "" } ?: "")
    }
    var merchant by remember(result) { mutableStateOf(result?.merchant ?: "") }
    var timeText by remember(result) {
        mutableStateOf(
            result?.let { CampusCardOcrParser.formatTime(it.occurredAt) }
                ?: CampusCardOcrParser.formatTime(System.currentTimeMillis())
        )
    }
    var typeHint by remember(result) { mutableStateOf(result?.typeHint ?: "EXPENSE") }
    var categoryName by remember(result) { mutableStateOf(result?.categoryName ?: "") }
    var localError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.recognize(uri)
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            Toast.makeText(context, "已记账", Toast.LENGTH_SHORT).show()
            viewModel.reset()
            onDismiss()
        }
    }

    fun chooseImage() {
        picker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                        "截图识别",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                HorizontalDivider()

                when {
                    state.processing -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator()
                            Text(
                                "正在离线识别中文…",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    }

                    result == null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "选择一张校园卡消费截图，使用设备上的离线中文 OCR 识别金额、商户和流水号。图片不会上传。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = ::chooseImage,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("选择截图") }
                            state.error?.let {
                                Text(
                                    it,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                state.thumbnail?.let { bitmap ->
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "截图缩略图",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 220.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                            }
                            item {
                                OutlinedTextField(
                                    value = amountText,
                                    onValueChange = { amountText = it },
                                    label = { Text("金额（元）") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            item {
                                OutlinedTextField(
                                    value = merchant,
                                    onValueChange = { merchant = it },
                                    label = { Text("商户") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            item {
                                OutlinedTextField(
                                    value = timeText,
                                    onValueChange = { timeText = it },
                                    label = { Text("交易时间（yyyy-MM-dd HH:mm:ss）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            result.serial?.let { serial ->
                                item {
                                    Text(
                                        "流水号：$serial（用于去重）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            item {
                                Text("类型", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        "EXPENSE" to "支出",
                                        "INCOME" to "收入",
                                        "REFUND" to "退款",
                                        "TRANSFER" to "转账"
                                    ).forEach { (value, label) ->
                                        FilterChip(
                                            selected = typeHint == value,
                                            onClick = { typeHint = value },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                            item {
                                OutlinedTextField(
                                    value = categoryName,
                                    onValueChange = { categoryName = it },
                                    label = { Text("分类建议（可空）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            (localError ?: state.error)?.let { message ->
                                item {
                                    Text(
                                        message,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(
                                            "识别文本",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Text(
                                            result.rawText.lines().take(8).joinToString("\n"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                            TextButton(
                                onClick = ::chooseImage,
                                modifier = Modifier.weight(1f)
                            ) { Text("重新选择") }
                            Button(
                                onClick = {
                                    localError = null
                                    val cents = BillParser.parseAmountCents(amountText)
                                    if (cents == null || cents <= 0L) {
                                        localError = "请输入有效金额"
                                        return@Button
                                    }
                                    val occurredAt = BillParser.parseTime(
                                        timeText,
                                        java.time.ZoneId.systemDefault()
                                    ) ?: result.occurredAt
                                    viewModel.save(
                                        typeHint = typeHint,
                                        amountCents = cents,
                                        occurredAt = occurredAt,
                                        merchant = merchant,
                                        categoryName = categoryName.ifBlank { null }
                                    )
                                },
                                enabled = !state.saving,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (state.saving) "保存中…" else "保存并记账") }
                        }
                    }
                }
            }
        }
    }
}

private fun money(cents: Long): String =
    String.format(java.util.Locale.getDefault(), "%.2f", cents / 100.0)
