package com.example.focusreminder.bookkeeping.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.content.ContextCompat
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
import com.example.focusreminder.bookkeeping.attachments.AttachmentEditorSection
import com.example.focusreminder.bookkeeping.attachments.AttachmentPolicy
import com.example.focusreminder.bookkeeping.attachments.AttachmentViewerDialog
import com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore
import com.example.focusreminder.bookkeeping.attachments.openVideoWithSystemPlayer
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.ai.AiAssistantNavigation
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.bookkeeping.importing.BillImportDialog
import com.example.focusreminder.bookkeeping.importing.BillImportViewModel
import com.example.focusreminder.notifications.ui.DraftReviewDialog
import com.example.focusreminder.notifications.ui.NotificationDraftViewModel
import com.example.focusreminder.bookkeeping.ocr.OcrImportDialog
import com.example.focusreminder.bookkeeping.ocr.OcrViewModel
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun BookkeepingScreen(viewModel: BookkeepingViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val showOnboarding by viewModel.showOnboarding.collectAsStateWithLifecycle()

    // 分类/账户查找表只随数据变化重建，避免每行渲染做 O(n) 线性扫描。
    val accountNames = remember(state.allAccounts) {
        state.allAccounts.associate { it.id to it.name }
    }
    val categoryNames = remember(state.allCategories) {
        state.allCategories.associate { it.id to it.name }
    }
    val categoryColors = remember(state.allCategories) {
        state.allCategories.mapNotNull { c -> c.color?.let { c.id to it } }.toMap()
    }
    val importViewModel: BillImportViewModel = viewModel()
    val draftViewModel: NotificationDraftViewModel = viewModel()
    val ocrViewModel: OcrViewModel = viewModel()
    val pendingDrafts by draftViewModel.pending.collectAsStateWithLifecycle()
    var showImportDialog by remember { mutableStateOf(false) }
    var showDraftDialog by remember { mutableStateOf(false) }
    var showOcrDialog by remember { mutableStateOf(false) }
    var showTransactionEditor by remember { mutableStateOf(false) }
    var prefillMealTag by remember { mutableStateOf<String?>(null) }
    var prefillCategoryId by remember { mutableStateOf<Long?>(null) }
    // 小组件 B 卡分类按钮直达：消费外部预填请求并打开「记一笔」弹窗
    val externalPrefill by BookkeepingNavigation.prefillCategoryId.collectAsStateWithLifecycle()
    LaunchedEffect(externalPrefill) {
        externalPrefill?.let { id ->
            prefillCategoryId = id
            showTransactionEditor = true
            BookkeepingNavigation.consume()
        }
    }
    // AI 助手锁灰卡「去查看 ›」直达：切换到目标账单所在月份
    val externalMonth by BookkeepingNavigation.requestedMonth.collectAsStateWithLifecycle()
    LaunchedEffect(externalMonth) {
        externalMonth?.let { month ->
            viewModel.selectMonth(month)
            BookkeepingNavigation.consumeMonth()
        }
    }
    var editingTransaction by remember { mutableStateOf<BookTransactionEntity?>(null) }
    var showEditTransactionDialog by remember { mutableStateOf(false) }
    var showBudgetEditor by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showBulkCategoryDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showManageDialog by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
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
                    Column(Modifier.weight(1f)) {
                        Text("记账", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "月度收支与预算",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "导入账单")
                    }
                    IconButton(onClick = { AiAssistantNavigation.openNewSession(AiContextTab.BOOKKEEPING) }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                    }
                    IconButton(onClick = { showManageDialog = true }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "账户与分类管理")
                    }
                }
            }

            if (pendingDrafts.isNotEmpty()) {
                item {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${pendingDrafts.size} 笔草稿待确认",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "来源通知，确认后记账",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { showDraftDialog = true }) { Text("查看") }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { viewModel.changeMonth(-1) }) { Text("‹") }
                    Text(
                        viewModel.formatMonth(state.month),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    TextButton(onClick = { viewModel.changeMonth(1) }) { Text("›") }
                }
            }

            if (selectionMode) {
                item {
                    BulkActionCard(
                        selectedCount = selectedIds.size,
                        visibleCount = state.visibleDayGroups.sumOf { it.transactions.size },
                        allSelected = selectedIds.size == state.visibleDayGroups.sumOf { it.transactions.size },
                        onSelectAll = {
                            selectedIds = state.visibleDayGroups
                                .flatMap { it.transactions }
                                .map { it.id }
                                .toSet()
                        },
                        onChangeCategory = { showBulkCategoryDialog = true },
                        onDelete = { showBulkDeleteConfirm = true },
                        onCancel = {
                            selectionMode = false
                            selectedIds = emptySet()
                        }
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    label = { Text("搜索商户、备注等") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.filterType == null,
                            onClick = { viewModel.setFilterType(null) },
                            label = { Text("全部") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.filterType == "EXPENSE",
                            onClick = { viewModel.setFilterType("EXPENSE") },
                            label = { Text("支出") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.filterType == "INCOME",
                            onClick = { viewModel.setFilterType("INCOME") },
                            label = { Text("收入") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.filterType == "TRANSFER",
                            onClick = { viewModel.setFilterType("TRANSFER") },
                            label = { Text("转账") }
                        )
                    }
                    item {
                        TextButton(onClick = { showFilterDialog = true }) {
                            Icon(Icons.Outlined.FilterList, contentDescription = null)
                            Text(
                                if (state.filterCategoryId != null || state.filterAccountId != null) {
                                    "筛选（已启用）"
                                } else {
                                    "筛选"
                                }
                            )
                        }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MoneyItem("支出", state.expenseCents, Color(0xFFE53935), viewModel)
                        MoneyItem("收入", state.incomeCents, Color(0xFF2E7D32), viewModel)
                        MoneyItem("结余", state.balanceCents, MaterialTheme.colorScheme.onSurface, viewModel)
                    }
                }
            }

            items(state.missingMeals, key = { "meal_hint_$it" }) { tag ->
                MissingMealHintRow(
                    mealLabel = BookTransactionEntity.mealLabel(tag).orEmpty(),
                    onDismiss = { viewModel.dismissMealHint(tag) },
                    onAdd = {
                        prefillMealTag = tag
                        showTransactionEditor = true
                    }
                )
            }

            item {
                BudgetCard(
                    state = state,
                    viewModel = viewModel,
                    onEdit = { showBudgetEditor = true }
                )
            }

            if (state.transactions.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(24.dp)) {
                            Text("这个月还没有流水", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "点右下角「记一笔」，开始记账。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (state.visibleDayGroups.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(24.dp)) {
                            Text("没有匹配的流水", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "调整搜索词后再试。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                state.visibleDayGroups.forEach { group ->
                    item(key = "day-${group.date}") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                viewModel.formatDate(group.date),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (group.expenseCents > 0) {
                                Text(
                                    "支出 ${viewModel.formatMoney(group.expenseCents)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (group.incomeCents > 0) {
                                Text(
                                    "  收入 ${viewModel.formatMoney(group.incomeCents)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF2E7D32)
                                )
                            }
                        }
                    }
                    items(group.transactions, key = { "tx-${it.id}" }) { transaction ->
                        TransactionRow(
                            transaction = transaction,
                            viewModel = viewModel,
                            accountNames = accountNames,
                            categoryNames = categoryNames,
                            categoryColors = categoryColors,
                            attachmentCount = state.attachmentCounts[transaction.id] ?: 0,
                            selectionMode = selectionMode,
                            selected = transaction.id in selectedIds,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (transaction.id in selectedIds) {
                                        selectedIds - transaction.id
                                    } else {
                                        selectedIds + transaction.id
                                    }
                                    if (selectedIds.isEmpty()) selectionMode = false
                                } else {
                                    editingTransaction = transaction
                                    showEditTransactionDialog = true
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + transaction.id
                            },
                            onDelete = { viewModel.deleteTransaction(transaction) }
                        )
                    }
                }
            }
        }

        androidx.compose.material3.ExtendedFloatingActionButton(
            onClick = {
                prefillMealTag = null
                prefillCategoryId = null
                showTransactionEditor = true
            },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("记一笔") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showTransactionEditor) {
        TransactionEditorDialog(
            state = state,
            viewModel = viewModel,
            prefillMealTag = prefillMealTag,
            prefillCategoryId = prefillCategoryId,
            onDismiss = {
                showTransactionEditor = false
                prefillMealTag = null
                prefillCategoryId = null
            }
        )
    }

    if (showEditTransactionDialog) {
        TransactionEditorDialog(
            state = state,
            viewModel = viewModel,
            transaction = editingTransaction,
            onDismiss = {
                showEditTransactionDialog = false
                editingTransaction = null
            }
        )
    }

    if (showBudgetEditor) {
        BudgetEditorDialog(
            state = state,
            viewModel = viewModel,
            onDismiss = { showBudgetEditor = false }
        )
    }

    if (showFilterDialog) {
        TransactionFilterDialog(
            state = state,
            viewModel = viewModel,
            onDismiss = { showFilterDialog = false }
        )
    }

    if (showManageDialog) {
        ManageBookkeepingDialog(
            state = state,
            viewModel = viewModel,
            onDismiss = { showManageDialog = false }
        )
    }

    if (showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("删除 ${selectedIds.size} 笔流水？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTransactions(selectedIds)
                    selectedIds = emptySet()
                    selectionMode = false
                    showBulkDeleteConfirm = false
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showBulkCategoryDialog) {
        val selectedTransactions = state.transactions.filter { it.id in selectedIds }
        val kinds = selectedTransactions
            .map { it.type }
            .filter { it != "TRANSFER" }
            .toSet()
        val allowedKind = kinds.singleOrNull()
        BulkCategoryDialog(
            categories = if (allowedKind == null) {
                emptyList()
            } else {
                state.categories.filter { it.kind == allowedKind }
            },
            onPick = { categoryId ->
                viewModel.updateTransactionsCategory(selectedIds, categoryId)
                selectedIds = emptySet()
                selectionMode = false
                showBulkCategoryDialog = false
            },
            onDismiss = { showBulkCategoryDialog = false }
        )
    }

    if (showOnboarding) {
        BookkeepingOnboardingDialog(
            state = state,
            viewModel = viewModel,
            onStartTransaction = {
                viewModel.completeOnboarding()
                showTransactionEditor = true
            },
            onDismiss = viewModel::completeOnboarding
        )
    }

    if (showImportDialog) {
        BillImportDialog(
            viewModel = importViewModel,
            onDismiss = { showImportDialog = false }
        )
    }

    if (showDraftDialog) {
        DraftReviewDialog(
            viewModel = draftViewModel,
            onDismiss = { showDraftDialog = false }
        )
    }

    if (showOcrDialog) {
        OcrImportDialog(
            viewModel = ocrViewModel,
            onDismiss = {
                showOcrDialog = false
                ocrViewModel.reset()
            }
        )
    }
}

@Composable
private fun MoneyItem(label: String, cents: Long, color: Color, viewModel: BookkeepingViewModel) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "¥${viewModel.formatMoney(cents)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun MissingMealHintRow(
    mealLabel: String,
    onDismiss: () -> Unit,
    onAdd: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "今天 $mealLabel 还没记",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFE65100),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("忽略", color = Color(0xFFE65100))
            }
            TextButton(onClick = onAdd) {
                Text("去补记", color = Color(0xFFE65100), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BudgetCard(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    onEdit: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "本月预算",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onEdit) { Text("设置") }
            }
            val budgetCents = state.effectiveBudgetCents
            if (budgetCents > 0L) {
                val progress = state.effectiveBudgetProgress
                val overPace = state.dayProgress != null && progress > state.dayProgress
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .align(Alignment.Center),
                        color = when {
                            progress >= 1f -> Color(0xFFE53935)
                            overPace || progress >= 0.8f -> Color(0xFFF9A825)
                            else -> MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    // 日期进度点：此刻「应该花到的位置」，支出进度越过它即为超前
                    state.dayProgress?.let { dayProgress ->
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .offset(x = (maxWidth - 2.dp) * dayProgress.coerceIn(0f, 1f))
                                .width(2.dp)
                                .height(12.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                    RoundedCornerShape(1.dp)
                                )
                        )
                    }
                }
                Text(
                    "已用 ¥${viewModel.formatMoney(state.netExpenseCents)} / ¥${viewModel.formatMoney(budgetCents)}" +
                        "（${(progress * 100).toInt()}%）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.dayProgress?.let { dayProgress ->
                    if (overPace) {
                        Text(
                            "超前消费：时间进度 ${(dayProgress * 100).toInt()}%，已用 ${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE53935)
                        )
                    } else {
                        Text(
                            "节奏正常：时间进度 ${(dayProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                state.monthProjectionCents?.let { projection ->
                    Text(
                        "照当前速度月底约 ¥${viewModel.formatMoney(projection)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.totalBudgetCents > 0L && state.livingExpenseCents > state.totalBudgetCents) {
                    Text(
                        "储蓄目标 ¥${viewModel.formatMoney(state.livingExpenseCents - state.totalBudgetCents)} / 月",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    "还没有设置生活费或预算",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.categoryBudgetRows.isNotEmpty()) {
                HorizontalDivider()
                state.categoryBudgetRows.take(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            row.category.name,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "¥${viewModel.formatMoney(row.spentCents)} / ¥${viewModel.formatMoney(row.limitCents)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (row.progress >= 1f) Color(0xFFE53935)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { row.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = if (row.progress >= 1f) Color(0xFFE53935)
                        else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransactionRow(
    transaction: BookTransactionEntity,
    viewModel: BookkeepingViewModel,
    accountNames: Map<Long, String>,
    categoryNames: Map<Long, String>,
    categoryColors: Map<Long, String>,
    attachmentCount: Int,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isExpense = transaction.type == "EXPENSE"
    val isIncome = transaction.type == "INCOME"
    val isTransfer = transaction.type == "TRANSFER"
    val color = when {
        isExpense -> Color(0xFFE53935)
        isIncome -> Color(0xFF2E7D32)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val title = when {
        isTransfer -> "转账"
        transaction.merchant.isNotBlank() -> transaction.merchant
        else -> categoryNames[transaction.categoryId] ?: "未分类"
    }
    val subtitle = buildString {
        if (!isTransfer) {
            append(categoryNames[transaction.categoryId] ?: "未分类")
            BookTransactionEntity.mealLabel(transaction.mealTag)?.let {
                append(" · ").append(it)
            }
            append(" · ")
        }
        append(accountNames[transaction.accountId].orEmpty())
        if (isTransfer) {
            append(" → ")
            append(accountNames[transaction.toAccountId].orEmpty())
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() }
                )
            } else {
                CategoryDot(categoryColors[transaction.categoryId])
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (transaction.suspectedDuplicate) {
                    Text(
                        "疑似重复",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF9A825)
                    )
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                transaction.note?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // v2.9.17：有附件的流水在金额前挂图片角标 ×N
            if (attachmentCount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = "附件",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "×$attachmentCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                (if (isExpense) "-" else if (isIncome) "+" else "") +
                    "¥" + viewModel.formatMoney(transaction.amountCents),
                style = MaterialTheme.typography.titleSmall,
                color = color,
                fontWeight = FontWeight.SemiBold
            )
            if (!selectionMode) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryDot(colorHex: String?) {
    val color = remember(colorHex) {
        try {
            if (colorHex != null) Color(android.graphics.Color.parseColor(colorHex))
            else Color(0xFF90A4AE)
        } catch (_: Exception) {
            Color(0xFF90A4AE)
        }
    }
    Box(
        Modifier
            .size(10.dp)
            .background(color, CircleShape)
    )
}

@Composable
private fun TransactionEditorDialog(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    transaction: BookTransactionEntity? = null,
    prefillMealTag: String? = null,
    prefillCategoryId: Long? = null,
    onDismiss: () -> Unit
) {
    var type by remember(transaction?.id) {
        mutableStateOf(transaction?.type ?: "EXPENSE")
    }
    var amountText by remember(transaction?.id) {
        mutableStateOf(transaction?.let { viewModel.formatMoney(it.amountCents) } ?: "")
    }
    var merchant by remember(transaction?.id) {
        mutableStateOf(transaction?.merchant ?: "")
    }
    var note by remember(transaction?.id) {
        mutableStateOf(transaction?.note ?: "")
    }
    var accountId by remember(transaction?.id) {
        mutableStateOf(
            transaction?.accountId?.takeIf { id -> state.accounts.any { it.id == id } }
                ?: state.accounts.firstOrNull()?.id
        )
    }
    var toAccountId by remember(transaction?.id) {
        mutableStateOf(
            transaction?.toAccountId?.takeIf { id -> state.accounts.any { it.id == id } }
                ?: state.accounts.drop(1).firstOrNull()?.id
                ?: state.accounts.firstOrNull()?.id
        )
    }
    val categoryOptions = state.categories.filter {
        it.kind == type && it.parentId == null
    }
    var categoryId by remember(transaction?.id, prefillCategoryId) {
        mutableStateOf(
            transaction?.categoryId?.takeIf { id -> categoryOptions.any { it.id == id } }
                ?: prefillCategoryId?.takeIf { id -> categoryOptions.any { it.id == id } }
                ?: categoryOptions.firstOrNull()?.id
        )
    }
    var occurredAtMillis by remember(transaction?.id) {
        mutableStateOf(transaction?.occurredAt ?: System.currentTimeMillis())
    }
    // 餐次：编辑时保留原值；新增时按缺餐预填或当前时间自动预选（6–10 早餐 / 11–14 午餐 / 17–20 晚餐）
    var mealTag by remember(transaction?.id) {
        mutableStateOf(
            if (transaction != null) {
                transaction.mealTag
            } else {
                prefillMealTag ?: BookTransactionEntity.mealTagFor(System.currentTimeMillis())
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    // ===== 附件（v2.9.17）：暂存新附件 + 编辑态移除已存附件，保存时统一落库 =====
    val store = viewModel.attachmentStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val txKey = transaction?.id
    // 已存附件（编辑态实时观察）；removedIds 在保存时统一删行+删文件
    var savedAttachments by remember(txKey) { mutableStateOf<List<BookTransactionAttachmentEntity>?>(null) }
    LaunchedEffect(txKey) {
        if (transaction != null) {
            viewModel.observeAttachments(transaction.id).collect { savedAttachments = it }
        }
    }
    var removedIds by remember(txKey) { mutableStateOf(setOf<Long>()) }
    var pending by remember(txKey) { mutableStateOf(listOf<BookkeepingAttachmentStore.StagedAttachment>()) }
    var processingCount by remember { mutableStateOf(0) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var viewerFile by remember { mutableStateOf<File?>(null) }
    var saving by remember { mutableStateOf(false) }

    // 回调里读委托变量取当前值；别在这里缓存 count（闭包会过期）
    fun currentTotalCount(): Int =
        savedAttachments.orEmpty().count { it.id !in removedIds } + pending.size

    fun toastLimit() {
        Toast.makeText(
            context,
            "每笔最多 ${AttachmentPolicy.MAX_PER_TRANSACTION} 个附件",
            Toast.LENGTH_SHORT
        ).show()
    }

    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            processingCount++
            scope.launch {
                val staged = runCatching { store.stageImageFromUri(uri) }.getOrNull()
                processingCount--
                when {
                    staged == null -> Toast.makeText(context, "添加失败：无法读取所选图片", Toast.LENGTH_SHORT).show()
                    currentTotalCount() >= AttachmentPolicy.MAX_PER_TRANSACTION -> {
                        staged.file.delete()
                        toastLimit()
                    }
                    else -> pending = pending + staged
                }
            }
        }
    }
    val pickVideoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            processingCount++
            scope.launch {
                val staged = runCatching { store.stageVideoFromUri(uri) }.getOrNull()
                processingCount--
                when {
                    staged == null -> Toast.makeText(context, "添加失败：仅支持常见图片/视频格式", Toast.LENGTH_SHORT).show()
                    currentTotalCount() >= AttachmentPolicy.MAX_PER_TRANSACTION -> {
                        staged.file.delete()
                        toastLimit()
                    }
                    else -> pending = pending + staged
                }
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (file == null) return@rememberLauncherForActivityResult
        if (!ok) {
            file.delete()
            return@rememberLauncherForActivityResult
        }
        processingCount++
        scope.launch {
            val staged = runCatching { store.stageCameraFile(file) }.getOrNull()
            processingCount--
            when {
                staged == null -> {
                    file.delete()
                    Toast.makeText(context, "照片处理失败", Toast.LENGTH_SHORT).show()
                }
                currentTotalCount() >= AttachmentPolicy.MAX_PER_TRANSACTION -> {
                    staged.file.delete()
                    toastLimit()
                }
                else -> pending = pending + staged
            }
        }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val file = pendingCameraFile
        if (granted && file != null) {
            cameraLauncher.launch(store.contentUriFor(file))
        } else {
            file?.delete()
            pendingCameraFile = null
            if (!granted) Toast.makeText(context, "没有相机权限，无法拍照", Toast.LENGTH_SHORT).show()
        }
    }
    fun startCapture() {
        val file = store.newCameraFile()
        pendingCameraFile = file
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            cameraLauncher.launch(store.contentUriFor(file))
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    fun openAttachment(file: File, kind: String, mime: String) {
        if (kind == BookTransactionAttachmentEntity.KIND_VIDEO) {
            if (!openVideoWithSystemPlayer(context, store, file, mime)) {
                Toast.makeText(context, "没有可播放视频的应用", Toast.LENGTH_SHORT).show()
            }
        } else {
            viewerFile = file
        }
    }
    // 取消/关闭：清掉没入库的暂存文件；保存成功走 onDismiss 不清理（文件已挂到流水）
    val dismissWithCleanup: () -> Unit = {
        pending.forEach { runCatching { it.file.delete() } }
        onDismiss()
    }

    Dialog(
        onDismissRequest = dismissWithCleanup,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (transaction == null) "记一笔" else "编辑流水",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = dismissWithCleanup) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "EXPENSE" to "支出",
                            "INCOME" to "收入",
                            "TRANSFER" to "转账"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = type == value,
                                onClick = {
                                    type = value
                                    categoryId = if (value == "TRANSFER") null else {
                                        state.categories.firstOrNull {
                                            it.kind == value && it.parentId == null
                                        }?.id
                                    }
                                },
                                label = { Text(label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("金额") },
                        prefix = { Text("¥ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (type != "TRANSFER") {
                        Text("分类", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categoryOptions, key = { it.id }) { category ->
                                FilterChip(
                                    selected = categoryId == category.id,
                                    onClick = { categoryId = category.id },
                                    label = { Text(category.name) }
                                )
                            }
                        }
                    }

                    Text("账户", style = MaterialTheme.typography.titleSmall)
                    AccountChips(
                        accounts = state.accounts,
                        selectedId = accountId,
                        onSelect = { accountId = it }
                    )
                    if (type == "EXPENSE") {
                        Text("餐次", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val mealOptions = listOf(
                                null to "不标",
                                BookTransactionEntity.MEAL_BREAKFAST to "早餐",
                                BookTransactionEntity.MEAL_LUNCH to "午餐",
                                BookTransactionEntity.MEAL_DINNER to "晚餐"
                            )
                            items(mealOptions, key = { it.first ?: "NONE" }) { (value, label) ->
                                FilterChip(
                                    selected = mealTag == value,
                                    onClick = { mealTag = value },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    if (type == "TRANSFER") {
                        Text("转入账户", style = MaterialTheme.typography.titleSmall)
                        AccountChips(
                            accounts = state.accounts,
                            selectedId = toAccountId,
                            onSelect = { toAccountId = it }
                        )
                    }

                    DateTimePickerField(
                        label = "时间",
                        epochMillis = occurredAtMillis,
                        onDateTimeChange = { occurredAtMillis = it }
                    )

                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("商户/对方") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    AttachmentEditorSection(
                        savedRows = savedAttachments.orEmpty(),
                        removedIds = removedIds,
                        pending = pending,
                        store = store,
                        canAdd = processingCount == 0 &&
                            AttachmentPolicy.canAdd(currentTotalCount()),
                        onAdd = { showSourceDialog = true },
                        onRemoveSaved = { row -> removedIds = removedIds + row.id },
                        onRemovePending = { staged ->
                            pending = pending - staged
                            staged.file.delete()
                        },
                        onOpen = { file, kind, mime -> openAttachment(file, kind, mime) }
                    )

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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(onClick = dismissWithCleanup, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            val amount = amountText.toBigDecimalOrNull()
                                ?.movePointRight(2)
                                ?.setScale(0, java.math.RoundingMode.HALF_UP)
                                ?.toLong()
                            val occurredAt = occurredAtMillis
                            when {
                                amount == null || amount <= 0L -> error = "请输入有效金额"
                                accountId == null -> error = "请选择账户"
                                type != "TRANSFER" && categoryId == null -> error = "请选择分类"
                                type == "TRANSFER" && toAccountId == accountId ->
                                    error = "转出和转入账户不能相同"

                                else -> {
                                    // v2.9.17：保存改成挂起拿 id/结果，附件随后落库
                                    error = null
                                    saving = true
                                    scope.launch {
                                        val ok = if (transaction == null) {
                                            val newId = viewModel.addTransaction(
                                                type = type,
                                                amountCents = amount,
                                                occurredAt = occurredAt,
                                                accountId = accountId,
                                                toAccountId = if (type == "TRANSFER") toAccountId else null,
                                                categoryId = if (type == "TRANSFER") null else categoryId,
                                                merchant = merchant,
                                                note = note,
                                                mealTag = mealTag
                                            )
                                            if (newId > 0L) {
                                                if (pending.isNotEmpty()) {
                                                    viewModel.attachStaged(newId, pending)
                                                }
                                                true
                                            } else {
                                                false
                                            }
                                        } else {
                                            val updated = viewModel.updateTransaction(
                                                id = transaction.id,
                                                type = type,
                                                amountCents = amount,
                                                occurredAt = occurredAt,
                                                accountId = accountId,
                                                toAccountId = if (type == "TRANSFER") toAccountId else null,
                                                categoryId = if (type == "TRANSFER") null else categoryId,
                                                merchant = merchant,
                                                note = note,
                                                mealTag = mealTag
                                            )
                                            if (updated) {
                                                if (removedIds.isNotEmpty()) {
                                                    viewModel.deleteAttachments(removedIds.toList())
                                                }
                                                if (pending.isNotEmpty()) {
                                                    viewModel.attachStaged(transaction.id, pending)
                                                }
                                            }
                                            updated
                                        }
                                        saving = false
                                        // 保存成功直接关（暂存文件已挂到流水，不清理）
                                        if (ok) onDismiss() else error = "保存失败，请重试"
                                    }
                                }
                            }
                        },
                        enabled = !saving,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (saving) "保存中…" else "保存")
                    }
                }
            }
        }
    }

    if (showSourceDialog) {
        AlertDialog(
            onDismissRequest = { showSourceDialog = false },
            title = { Text("添加附件") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            showSourceDialog = false
                            startCapture()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("拍照") }
                    TextButton(
                        onClick = {
                            showSourceDialog = false
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("相册选图片") }
                    TextButton(
                        onClick = {
                            showSourceDialog = false
                            pickVideoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("相册选视频") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSourceDialog = false }) { Text("取消") }
            }
        )
    }

    viewerFile?.let { file ->
        AttachmentViewerDialog(
            file = file,
            store = store,
            onDismiss = { viewerFile = null }
        )
    }
}

@Composable
private fun AccountChips(
    accounts: List<BookAccountEntity>,
    selectedId: Long?,
    onSelect: (Long) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(accounts, key = { it.id }) { account ->
            FilterChip(
                selected = selectedId == account.id,
                onClick = { onSelect(account.id) },
                label = { Text(account.name) }
            )
        }
    }
}

@Composable
private fun BudgetEditorDialog(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    onDismiss: () -> Unit
) {
    val totalBudget = state.budgets.firstOrNull { it.scopeType == "TOTAL" }
    var totalText by remember {
        mutableStateOf(
            if (totalBudget != null) viewModel.formatMoney(totalBudget.monthlyLimitCents) else ""
        )
    }
    var livingText by remember {
        mutableStateOf(
            if (state.livingExpenseCents > 0L) viewModel.formatMoney(state.livingExpenseCents) else ""
        )
    }
    val expenseCategories = state.categories.filter { it.kind == "EXPENSE" && it.parentId == null }
    val amounts = remember {
        mutableStateMapOf<Long, String>().apply {
            expenseCategories.forEach { category ->
                val budget = state.budgets.firstOrNull {
                    it.scopeType == "CATEGORY" && it.categoryId == category.id
                }
                put(
                    category.id,
                    if (budget != null) viewModel.formatMoney(budget.monthlyLimitCents) else ""
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "预算设置",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = livingText,
                        onValueChange = { livingText = it },
                        label = { Text("月生活费") },
                        prefix = { Text("¥ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = it },
                        label = { Text("月度总预算（留空 = 按生活费）") },
                        prefix = { Text("¥ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "分类预算（留空表示不设置）",
                        style = MaterialTheme.typography.titleSmall
                    )
                    expenseCategories.forEach { category ->
                        OutlinedTextField(
                            value = amounts[category.id].orEmpty(),
                            onValueChange = { amounts[category.id] = it },
                            label = { Text(category.name) },
                            prefix = { Text("¥ ") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            val livingCents = livingText.toBigDecimalOrNull()
                                ?.movePointRight(2)
                                ?.setScale(0, java.math.RoundingMode.HALF_UP)
                                ?.toLong() ?: 0L
                            val totalCents = totalText.toBigDecimalOrNull()
                                ?.movePointRight(2)
                                ?.setScale(0, java.math.RoundingMode.HALF_UP)
                                ?.toLong() ?: 0L
                            val categoryAmounts = amounts.mapValues { (_, value) ->
                                value.toBigDecimalOrNull()
                                    ?.movePointRight(2)
                                    ?.setScale(0, java.math.RoundingMode.HALF_UP)
                                    ?.toLong() ?: 0L
                            }
                            viewModel.saveLivingExpense(livingCents)
                            viewModel.saveBudgets(totalCents, categoryAmounts)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存")
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionFilterDialog(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    onDismiss: () -> Unit
) {
    var categoryId by remember { mutableStateOf(state.filterCategoryId) }
    var accountId by remember { mutableStateOf(state.filterAccountId) }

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
                        "筛选流水",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("分类", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = categoryId == null,
                                onClick = { categoryId = null },
                                label = { Text("全部分类") }
                            )
                        }
                        items(state.categories, key = { it.id }) { category ->
                            FilterChip(
                                selected = categoryId == category.id,
                                onClick = { categoryId = category.id },
                                label = { Text(category.name) }
                            )
                        }
                    }

                    Text("账户", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = accountId == null,
                                onClick = { accountId = null },
                                label = { Text("全部账户") }
                            )
                        }
                        items(state.accounts, key = { it.id }) { account ->
                            FilterChip(
                                selected = accountId == account.id,
                                onClick = { accountId = account.id },
                                label = { Text(account.name) }
                            )
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        onClick = {
                            viewModel.setFilters(null, null)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("清除")
                    }
                    Button(
                        onClick = {
                            viewModel.setFilters(categoryId, accountId)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("应用")
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkActionCard(
    selectedCount: Int,
    visibleCount: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onChangeCategory: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "已选 $selectedCount 笔",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text("取消") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onSelectAll,
                    enabled = !allSelected && visibleCount > 0
                ) { Text(if (allSelected) "已全选" else "全选") }
                TextButton(onClick = onChangeCategory) { Text("改分类") }
                TextButton(
                    onClick = onDelete,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = Color(0xFFE53935)
                    )
                ) { Text("删除") }
            }
        }
    }
}

@Composable
private fun BulkCategoryDialog(
    categories: List<BookCategoryEntity>,
    onPick: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("批量修改分类") },
        text = {
            if (categories.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("选中流水类型不一致或包含转账。")
                    Text(
                        "转账不支持分类，请只选支出或收入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item {
                        TextButton(
                            onClick = { onPick(null) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("清除分类") }
                    }
                    items(categories, key = { it.id }) { category ->
                        TextButton(
                            onClick = { onPick(category.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(category.name) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
