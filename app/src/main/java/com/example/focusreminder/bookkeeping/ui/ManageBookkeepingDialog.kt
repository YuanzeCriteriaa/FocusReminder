package com.example.focusreminder.bookkeeping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity

@Composable
fun ManageBookkeepingDialog(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    var editingAccount by remember { mutableStateOf<BookAccountEntity?>(null) }
    var addingAccount by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<BookCategoryEntity?>(null) }
    var addingCategory by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "账户与分类管理",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()

                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        label = { Text("账户") }
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text("分类") }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (tab == 0) {
                        TextButton(onClick = { addingAccount = true }) { Text("＋ 添加账户") }
                        state.allAccounts.forEach { account ->
                            Card(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            account.name,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            accountTypeLabel(account.type) +
                                                if (account.archived) " · 已归档" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { editingAccount = account }) {
                                        Text("编辑")
                                    }
                                    TextButton(
                                        onClick = {
                                            viewModel.setAccountArchived(
                                                account.id,
                                                !account.archived
                                            )
                                        }
                                    ) {
                                        Text(if (account.archived) "恢复" else "归档")
                                    }
                                }
                            }
                        }
                    } else {
                        TextButton(onClick = { addingCategory = true }) { Text("＋ 添加分类") }
                        state.allCategories.forEach { category ->
                            Card(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            category.name,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            (if (category.kind == "EXPENSE") "支出" else "收入") +
                                                (if (category.builtIn) " · 内置" else " · 自定义") +
                                                if (category.archived) " · 已归档" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { editingCategory = category }) {
                                        Text("编辑")
                                    }
                                    TextButton(
                                        onClick = {
                                            viewModel.setCategoryArchived(
                                                category.id,
                                                !category.archived
                                            )
                                        }
                                    ) {
                                        Text(if (category.archived) "恢复" else "归档")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (addingAccount || editingAccount != null) {
        AccountEditDialog(
            initial = editingAccount,
            onDismiss = {
                addingAccount = false
                editingAccount = null
            },
            onSave = { name, type ->
                val current = editingAccount
                if (current == null) {
                    viewModel.addAccount(name, type)
                } else {
                    viewModel.updateAccount(current.id, name, type)
                }
                addingAccount = false
                editingAccount = null
            }
        )
    }

    if (addingCategory || editingCategory != null) {
        CategoryEditDialog(
            initial = editingCategory,
            onDismiss = {
                addingCategory = false
                editingCategory = null
            },
            onSave = { name, kind ->
                val current = editingCategory
                if (current == null) {
                    viewModel.addCategory(name, kind)
                } else {
                    viewModel.updateCategory(current.id, name, kind)
                }
                addingCategory = false
                editingCategory = null
            }
        )
    }
}

@Composable
private fun AccountEditDialog(
    initial: BookAccountEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var type by remember { mutableStateOf(initial?.type ?: "CUSTOM") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加账户" else "编辑账户") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "WECHAT" to "微信",
                        "ALIPAY" to "支付宝",
                        "BANK" to "银行卡"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = type == value,
                            onClick = { type = value },
                            label = { Text(label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "CASH" to "现金",
                        "CAMPUS_CARD" to "校园卡",
                        "CUSTOM" to "自定义"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = type == value,
                            onClick = { type = value },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, type) },
                enabled = name.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun CategoryEditDialog(
    initial: BookCategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var kind by remember { mutableStateOf(initial?.kind ?: "EXPENSE") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加分类" else "编辑分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("分类名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == "EXPENSE",
                        onClick = { kind = "EXPENSE" },
                        label = { Text("支出分类") }
                    )
                    FilterChip(
                        selected = kind == "INCOME",
                        onClick = { kind = "INCOME" },
                        label = { Text("收入分类") }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, kind) },
                enabled = name.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun accountTypeLabel(type: String): String = when (type) {
    "WECHAT" -> "微信"
    "ALIPAY" -> "支付宝"
    "BANK" -> "银行卡"
    "CASH" -> "现金"
    "CAMPUS_CARD" -> "校园卡"
    else -> "自定义"
}
