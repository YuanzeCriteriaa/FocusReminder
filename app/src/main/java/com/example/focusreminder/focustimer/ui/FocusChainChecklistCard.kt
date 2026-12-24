package com.example.focusreminder.focustimer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.focusreminder.focustimer.data.ChainChecklistItem
import com.example.focusreminder.focustimer.data.ChainNodeSummary

/**
 * 叶子内嵌步骤清单复用组件（v2.18.0 5D 方案）：
 * - 末端叶子：支持新增、勾选、编辑与删除步骤；
 * - 全部步骤勾选但节点尚未完成时，展示柔和提示条附「标记完成」按钮（半自动提示，不静默完结）；
 * - 非叶子节点（已拆出子节点）：若拆分前保留了步骤，以柔和只读样式展示。
 */
@Composable
fun FocusChainChecklistSection(
    node: ChainNodeSummary,
    readOnly: Boolean = false,
    compact: Boolean = false,
    onAddItem: (text: String) -> Unit,
    onToggleItem: (itemId: String) -> Unit,
    onEditItem: (itemId: String, newText: String) -> Unit,
    onRemoveItem: (itemId: String) -> Unit,
    onMarkNodeCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEditable = !readOnly && node.isLeaf
    var draft by remember(node.id) { mutableStateOf("") }
    var editingItem by remember(node.id) { mutableStateOf<ChainChecklistItem?>(null) }

    if (!node.isLeaf && node.checklist.isEmpty()) return
    if (readOnly && node.checklist.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (!node.isLeaf) "拆分前步骤（只读）" else "步骤清单",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (node.checklistTotal > 0) {
                Text(
                    text = "${node.checklistDone}/${node.checklistTotal}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (node.allChecklistDone) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        if (node.checklist.isEmpty() && isEditable) {
            Text(
                text = "暂无步骤，可拆成 2–5 个小动作打勾推进。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            node.checklist.forEachIndexed { idx, item ->
                ChecklistItemRow(
                    item = item,
                    editable = isEditable,
                    compact = compact,
                    onToggle = { onToggleItem(item.id) },
                    onRequestEdit = { editingItem = item },
                    onRemove = { onRemoveItem(item.id) }
                )
                if (idx < node.checklist.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                }
            }
        }

        if (isEditable && node.allChecklistDone && !node.isCompleted) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "全部步骤已完成，标记本节完成？",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onMarkNodeCompleted) {
                        Text("标记完成")
                    }
                }
            }
        }

        if (isEditable) {
            fun submitDraft() {
                val clean = draft.trim()
                if (clean.isNotEmpty()) {
                    onAddItem(clean)
                    draft = ""
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("添加下一步…", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitDraft() }),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    enabled = draft.trim().isNotEmpty(),
                    onClick = { submitDraft() }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "添加步骤"
                    )
                }
            }
        }
    }

    editingItem?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.text) }
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("编辑步骤") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("步骤内容") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.trim().isNotEmpty(),
                    onClick = {
                        onEditItem(target.id, text.trim())
                        editingItem = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ChecklistItemRow(
    item: ChainChecklistItem,
    editable: Boolean,
    compact: Boolean,
    onToggle: () -> Unit,
    onRequestEdit: () -> Unit,
    onRemove: () -> Unit
) {
    val verticalPad = if (compact) 2.dp else 4.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (editable) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(vertical = verticalPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (editable) {
            Checkbox(
                checked = item.done,
                onCheckedChange = { onToggle() },
                modifier = Modifier.size(34.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = if (item.done) "已完成" else "未完成",
                tint = if (item.done) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(16.dp)
            )
        }
        Text(
            text = item.text,
            style = MaterialTheme.typography.bodySmall,
            color = if (item.done) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        )
        if (editable && !compact) {
            IconButton(onClick = onRequestEdit, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "编辑步骤",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除步骤",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
