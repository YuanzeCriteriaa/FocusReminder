package com.example.focusreminder.notifications.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.core.database.NotificationRuleEntity

@Composable
fun NotificationRulesDialog(
    viewModel: NotificationRuleViewModel,
    onDismiss: () -> Unit
) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    var editingRule by remember { mutableStateOf<NotificationRuleEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f),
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
                        "通知解析规则",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        editingRule = null
                        showEditor = true
                    }) { Text("添加") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(
                            "通知监听开启后，规则按优先级从高到低匹配微信/支付宝通知；" +
                                "金额正则需包含第 1 个捕获组。未命中规则的通知不会生成草稿。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(rules, key = { it.id }) { rule ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            rule.name,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            buildString {
                                                append(packageLabel(rule.packageName))
                                                rule.senderKeyword?.takeIf { it.isNotBlank() }?.let {
                                                    append(" · 发送方含「$it」")
                                                }
                                                rule.bodyKeyword?.takeIf { it.isNotBlank() }?.let {
                                                    append(" · 正文含「$it」")
                                                }
                                                append(" · ${typeLabel(rule.typeHint)}")
                                                append(" · 优先级 ${rule.priority}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { viewModel.setEnabled(rule.id, it) }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (rule.builtIn) {
                                        Text(
                                            "内置",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(end = 8.dp)
                                        )
                                    } else {
                                        TextButton(onClick = { viewModel.delete(rule.id) }) {
                                            Text("删除")
                                        }
                                    }
                                    TextButton(onClick = {
                                        editingRule = rule
                                        showEditor = true
                                    }) { Text("编辑") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        NotificationRuleEditorDialog(
            rule = editingRule,
            onSave = { name, packageName, sender, body, amount, merchant, type, account, category, priority, enabled ->
                viewModel.save(
                    id = editingRule?.id ?: 0L,
                    name = name,
                    packageName = packageName,
                    senderKeyword = sender,
                    bodyKeyword = body,
                    amountRegex = amount,
                    merchantRegex = merchant,
                    typeHint = type,
                    accountType = account,
                    categoryName = category,
                    priority = priority,
                    enabled = enabled
                )
                showEditor = false
                editingRule = null
            },
            onDismiss = {
                showEditor = false
                editingRule = null
            }
        )
    }
}

@Composable
private fun NotificationRuleEditorDialog(
    rule: NotificationRuleEntity?,
    onSave: (
        String, String?, String?, String?, String?, String?,
        String, String?, String?, Int, Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(rule?.name ?: "") }
    var packageName by remember { mutableStateOf(rule?.packageName) }
    var sender by remember { mutableStateOf(rule?.senderKeyword ?: "") }
    var body by remember { mutableStateOf(rule?.bodyKeyword ?: "") }
    var amountRegex by remember { mutableStateOf(rule?.amountRegex ?: "") }
    var merchantRegex by remember { mutableStateOf(rule?.merchantRegex ?: "") }
    var typeHint by remember { mutableStateOf(rule?.typeHint ?: "AUTO") }
    var accountType by remember { mutableStateOf(rule?.accountType) }
    var categoryName by remember { mutableStateOf(rule?.categoryName ?: "") }
    var priorityText by remember { mutableStateOf((rule?.priority ?: 100).toString()) }
    var enabled by remember { mutableStateOf(rule?.enabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (rule == null) "新建通知规则" else "编辑通知规则",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("规则名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("应用", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = packageName == null,
                            onClick = { packageName = null },
                            label = { Text("任意") }
                        )
                        FilterChip(
                            selected = packageName == "com.tencent.mm",
                            onClick = { packageName = "com.tencent.mm" },
                            label = { Text("微信") }
                        )
                        FilterChip(
                            selected = packageName == "com.eg.android.AlipayGphone",
                            onClick = { packageName = "com.eg.android.AlipayGphone" },
                            label = { Text("支付宝") }
                        )
                    }

                    OutlinedTextField(
                        value = sender,
                        onValueChange = { sender = it },
                        label = { Text("发送方关键词（可空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("正文关键词（可空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = amountRegex,
                        onValueChange = { amountRegex = it },
                        label = { Text("金额正则（可空，需含第 1 捕获组）") },
                        placeholder = { Text("([0-9]+(?:\\.[0-9]{1,2})?)\\s*元") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = merchantRegex,
                        onValueChange = { merchantRegex = it },
                        label = { Text("商户正则（可空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("类型", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "AUTO" to "自动",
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

                    Text("默认账户", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            null to "不指定",
                            "WECHAT" to "微信",
                            "ALIPAY" to "支付宝",
                            "BANK" to "银行卡",
                            "CASH" to "现金",
                            "CAMPUS_CARD" to "校园卡"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = accountType == value,
                                onClick = { accountType = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = categoryName,
                        onValueChange = { categoryName = it },
                        label = { Text("默认分类名称（可空，自动猜测）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = priorityText,
                        onValueChange = { priorityText = it },
                        label = { Text("优先级（数字越大越优先）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("启用", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.weight(1f))
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                error = "请输入规则名称"
                                return@Button
                            }
                            val priority = priorityText.toIntOrNull()
                            if (priority == null) {
                                error = "优先级需要是数字"
                                return@Button
                            }
                            onSave(
                                name.trim(),
                                packageName,
                                sender.trim().ifBlank { null },
                                body.trim().ifBlank { null },
                                amountRegex.trim().ifBlank { null },
                                merchantRegex.trim().ifBlank { null },
                                typeHint,
                                accountType,
                                categoryName.trim().ifBlank { null },
                                priority,
                                enabled
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("保存") }
                }
            }
        }
    }
}

private fun packageLabel(packageName: String?): String = when (packageName) {
    "com.tencent.mm" -> "微信"
    "com.eg.android.AlipayGphone" -> "支付宝"
    else -> "任意应用"
}

private fun typeLabel(type: String): String = when (type) {
    "EXPENSE" -> "支出"
    "INCOME" -> "收入"
    "REFUND" -> "退款"
    "TRANSFER" -> "转账"
    else -> "自动"
}
