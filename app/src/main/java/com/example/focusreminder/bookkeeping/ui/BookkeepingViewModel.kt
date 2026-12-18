package com.example.focusreminder.bookkeeping.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookBudgetEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryBudgetRow(
    val category: BookCategoryEntity,
    val limitCents: Long,
    val spentCents: Long
) {
    val progress: Float
        get() = if (limitCents <= 0L) 0f else spentCents.toFloat() / limitCents.toFloat()
}

data class DayGroup(
    val date: LocalDate,
    val transactions: List<BookTransactionEntity>,
    val expenseCents: Long,
    val incomeCents: Long
)

data class BookkeepingUiState(
    val month: YearMonth = YearMonth.now(),
    val accounts: List<BookAccountEntity> = emptyList(),
    val allAccounts: List<BookAccountEntity> = emptyList(),
    val categories: List<BookCategoryEntity> = emptyList(),
    val allCategories: List<BookCategoryEntity> = emptyList(),
    val budgets: List<BookBudgetEntity> = emptyList(),
    val transactions: List<BookTransactionEntity> = emptyList(),
    val visibleDayGroups: List<DayGroup> = emptyList(),
    val searchQuery: String = "",
    val filterType: String? = null,
    val filterCategoryId: Long? = null,
    val filterAccountId: Long? = null,
    val expenseCents: Long = 0L,
    val incomeCents: Long = 0L,
    val netExpenseCents: Long = 0L,
    val refundCents: Long = 0L,
    val netExpenseByCategory: Map<Long, Long> = emptyMap(),
    val netExpenseByDay: Map<LocalDate, Long> = emptyMap(),
    val totalBudgetCents: Long = 0L,
    val livingExpenseCents: Long = 0L,
    /** 当月日期进度 0..1；查看历史月份时为 null（不显示预测/超前判断）。 */
    val dayProgress: Float? = null,
    /** 照当前速度月底预计支出；仅当月且已过至少一天时有值。 */
    val monthProjectionCents: Long? = null,
    /** 今天已过时段但没打对应餐次标的餐（BREAKFAST/LUNCH/DINNER）。 */
    val missingMeals: List<String> = emptyList(),
    val categoryBudgetRows: List<CategoryBudgetRow> = emptyList(),
    val dayGroups: List<DayGroup> = emptyList(),
    /** 交易 id → 附件数（v2.9.17，列表角标）。 */
    val attachmentCounts: Map<Long, Int> = emptyMap()
) {
    val balanceCents: Long get() = incomeCents - expenseCents
    val totalBudgetProgress: Float
        get() = if (totalBudgetCents <= 0L) 0f else netExpenseCents.toFloat() / totalBudgetCents.toFloat()
    /** 月预算可选：未单独设置时默认等于月生活费。 */
    val effectiveBudgetCents: Long
        get() = if (totalBudgetCents > 0L) totalBudgetCents else livingExpenseCents
    val effectiveBudgetProgress: Float
        get() = if (effectiveBudgetCents <= 0L) 0f else netExpenseCents.toFloat() / effectiveBudgetCents.toFloat()
}

@OptIn(ExperimentalCoroutinesApi::class)
class BookkeepingViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container.bookkeepingRepository
    private val zone = ZoneId.systemDefault()
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _month = MutableStateFlow(YearMonth.now())
    private val _state = MutableStateFlow(BookkeepingUiState())
    val state: StateFlow<BookkeepingUiState> = _state.asStateFlow()

    private val _showOnboarding = MutableStateFlow(!prefs.getBoolean(KEY_ONBOARDED, false))
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    init {
        _state.update {
            it.copy(livingExpenseCents = prefs.getLong(KEY_LIVING_EXPENSE, 0L))
        }
        viewModelScope.launch {
            repository.accounts.collect { accounts ->
                _state.update { it.copy(accounts = accounts) }
                recompute()
            }
        }
        viewModelScope.launch {
            repository.allAccounts.collect { accounts ->
                _state.update { it.copy(allAccounts = accounts) }
                recompute()
            }
        }
        viewModelScope.launch {
            repository.categories.collect { categories ->
                _state.update { it.copy(categories = categories) }
                recompute()
            }
        }
        viewModelScope.launch {
            repository.allCategories.collect { categories ->
                _state.update { it.copy(allCategories = categories) }
                recompute()
            }
        }
        viewModelScope.launch {
            repository.budgets.collect { budgets ->
                _state.update { it.copy(budgets = budgets) }
                recompute()
            }
        }
        viewModelScope.launch {
            _month.flatMapLatest { month ->
                repository.observeTransactions(
                    startAt = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    endAt = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                )
            }.collect { transactions ->
                _state.update { it.copy(month = _month.value, transactions = transactions) }
                recompute()
            }
        }
        viewModelScope.launch {
            repository.observeAttachmentCounts().collect { rows ->
                _state.update { it.copy(attachmentCounts = rows.associate { r -> r.transactionId to r.cnt }) }
            }
        }
    }

    fun changeMonth(delta: Long) {
        _month.update { it.plusMonths(delta) }
        recompute()
    }

    fun selectMonth(month: YearMonth) {
        _month.value = month
        recompute()
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        recompute()
    }

    fun setFilterType(type: String?) {
        _state.update { it.copy(filterType = type) }
        recompute()
    }

    fun setFilters(categoryId: Long?, accountId: Long?) {
        _state.update { it.copy(filterCategoryId = categoryId, filterAccountId = accountId) }
        recompute()
    }

    fun clearFilters() {
        _state.update {
            it.copy(
                searchQuery = "",
                filterType = null,
                filterCategoryId = null,
                filterAccountId = null
            )
        }
        recompute()
    }

    /** v2.9.17 改为挂起返回新 id：编辑弹窗保存后要拿 id 挂附件。 */
    suspend fun addTransaction(
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?,
        mealTag: String? = null
    ): Long = repository.addManualTransaction(
        type = type,
        amountCents = amountCents,
        occurredAt = occurredAt,
        accountId = accountId,
        toAccountId = toAccountId,
        categoryId = categoryId,
        merchant = merchant,
        note = note,
        mealTag = mealTag
    )

    fun deleteTransaction(transaction: BookTransactionEntity) {
        viewModelScope.launch { repository.deleteTransaction(transaction.id) }
    }

    /** v2.9.17 改为挂起返回是否成功。 */
    suspend fun updateTransaction(
        id: Long,
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?,
        mealTag: String? = null
    ): Boolean = repository.updateTransaction(
        id = id,
        type = type,
        amountCents = amountCents,
        occurredAt = occurredAt,
        accountId = accountId,
        toAccountId = toAccountId,
        categoryId = categoryId,
        merchant = merchant,
        note = note,
        mealTag = mealTag
    )

    fun deleteTransactions(ids: Set<Long>) {
        viewModelScope.launch { repository.deleteTransactions(ids.toList()) }
    }

    fun updateTransactionsCategory(ids: Set<Long>, categoryId: Long?) {
        viewModelScope.launch { repository.updateTransactionsCategory(ids.toList(), categoryId) }
    }

    // ===== 记账附件（v2.9.17）=====

    /** 编辑弹窗取附件仓（暂存文件/拍照目标/缩略图解码都走它）。 */
    val attachmentStore: com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore
        get() = getApplication<FocusBookApplication>().container.bookkeepingAttachmentStore

    fun observeAttachments(transactionId: Long) = repository.observeAttachments(transactionId)

    suspend fun attachStaged(
        transactionId: Long,
        staged: List<com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore.StagedAttachment>
    ) {
        if (staged.isNotEmpty()) repository.insertAttachments(transactionId, staged)
    }

    suspend fun deleteAttachments(ids: List<Long>) {
        repository.deleteAttachmentsByIds(ids)
    }

    fun addAccount(name: String, type: String) {
        viewModelScope.launch { repository.addAccount(name, type) }
    }

    fun updateAccount(id: Long, name: String, type: String) {
        viewModelScope.launch { repository.updateAccount(id, name, type) }
    }

    fun setAccountArchived(id: Long, archived: Boolean) {
        viewModelScope.launch { repository.setAccountArchived(id, archived) }
    }

    fun addCategory(name: String, kind: String) {
        viewModelScope.launch { repository.addCategory(name, kind) }
    }

    fun updateCategory(id: Long, name: String, kind: String) {
        viewModelScope.launch { repository.updateCategory(id, name, kind) }
    }

    fun setCategoryArchived(id: Long, archived: Boolean) {
        viewModelScope.launch { repository.setCategoryArchived(id, archived) }
    }

    fun saveBudgets(totalCents: Long, categoryAmounts: Map<Long, Long>) {
        viewModelScope.launch {
            repository.upsertBudget("TOTAL", null, totalCents)
            categoryAmounts.forEach { (categoryId, limit) ->
                repository.upsertBudget("CATEGORY", categoryId, limit)
            }
        }
    }

    fun saveLivingExpense(cents: Long) {
        prefs.edit().putLong(KEY_LIVING_EXPENSE, cents.coerceAtLeast(0L)).apply()
        _state.update { it.copy(livingExpenseCents = cents.coerceAtLeast(0L)) }
    }

    /** 忽略今天的某餐缺餐提示（只对今天生效，明天自动重置）。 */
    fun dismissMealHint(tag: String) {
        val today = LocalDate.now(zone)
        val updated = prefs.getStringSet(KEY_MEAL_DISMISSED, emptySet()).orEmpty()
            .filter { it.startsWith("$today:") } + "$today:$tag"
        prefs.edit().putStringSet(KEY_MEAL_DISMISSED, updated.toSet()).apply()
        recompute()
    }

    fun completeOnboarding() {
        prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
        _showOnboarding.value = false
    }

    private fun recompute() {
        val current = _state.value
        val grossExpense = current.transactions
            .filter { it.type == "EXPENSE" }
            .sumOf { it.amountCents }
        val grossIncome = current.transactions
            .filter { it.type == "INCOME" }
            .sumOf { it.amountCents }
        val byId = current.transactions.associateBy { it.id }
        val matchedRefunds = current.transactions.filter {
            it.type == "INCOME" && it.refundOfTransactionId != null
        }
        val refundTotal = matchedRefunds.sumOf { it.amountCents }
        val netExpense = (grossExpense - refundTotal).coerceAtLeast(0L)
        val totalBudget = current.budgets
            .firstOrNull { it.scopeType == "TOTAL" }
            ?.monthlyLimitCents ?: 0L

        val today = LocalDate.now(zone)
        val dayProgress = if (current.month == YearMonth.from(today)) {
            today.dayOfMonth.toFloat() / current.month.lengthOfMonth().toFloat()
        } else {
            null
        }
        val monthProjectionCents = dayProgress
            ?.takeIf { it > 0f }
            ?.let { (netExpense / it).toLong() }

        // 缺餐提示：某餐时段已过、今天没有带该餐次标的支出、且未被用户忽略
        val missingMeals = if (current.month == YearMonth.from(today)) {
            val dismissed = prefs.getStringSet(KEY_MEAL_DISMISSED, emptySet()).orEmpty()
            val taggedToday = current.transactions
                .filter {
                    it.type == "EXPENSE" && it.mealTag != null &&
                        Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() == today
                }
                .mapNotNull { it.mealTag }
                .toSet()
            val hour = LocalTime.now(zone).hour
            listOf(
                BookTransactionEntity.MEAL_BREAKFAST to 10,
                BookTransactionEntity.MEAL_LUNCH to 14,
                BookTransactionEntity.MEAL_DINNER to 20
            ).filter { (tag, endHour) ->
                hour >= endHour && tag !in taggedToday && "$today:$tag" !in dismissed
            }.map { it.first }
        } else {
            emptyList()
        }

        val expenseByCategory = mutableMapOf<Long, Long>()
        current.transactions
            .filter { it.type == "EXPENSE" && it.categoryId != null }
            .forEach { transaction ->
                val categoryId = transaction.categoryId ?: return@forEach
                expenseByCategory[categoryId] =
                    (expenseByCategory[categoryId] ?: 0L) + transaction.amountCents
            }
        matchedRefunds.forEach { refund ->
            val originalCategory = refund.refundOfTransactionId
                ?.let { byId[it] }
                ?.categoryId
                ?: return@forEach
            expenseByCategory[originalCategory] =
                ((expenseByCategory[originalCategory] ?: 0L) - refund.amountCents)
                    .coerceAtLeast(0L)
        }

        val expenseByDay = mutableMapOf<LocalDate, Long>()
        current.transactions
            .filter { it.type == "EXPENSE" }
            .forEach { transaction ->
                val date = Instant.ofEpochMilli(transaction.occurredAt)
                    .atZone(zone)
                    .toLocalDate()
                expenseByDay[date] = (expenseByDay[date] ?: 0L) + transaction.amountCents
            }
        matchedRefunds.forEach { refund ->
            val original = refund.refundOfTransactionId?.let { byId[it] }
            val date = original?.let {
                Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate()
            } ?: Instant.ofEpochMilli(refund.occurredAt).atZone(zone).toLocalDate()
            expenseByDay[date] = ((expenseByDay[date] ?: 0L) - refund.amountCents)
                .coerceAtLeast(0L)
        }

        val categoryBudgetRows = current.budgets
            .filter { it.scopeType == "CATEGORY" && it.categoryId != null }
            .mapNotNull { budget ->
                val category = current.categories.firstOrNull { it.id == budget.categoryId }
                    ?: return@mapNotNull null
                CategoryBudgetRow(
                    category = category,
                    limitCents = budget.monthlyLimitCents,
                    spentCents = expenseByCategory[category.id] ?: 0L
                )
            }
            .sortedByDescending { it.progress }

        val dayGroups = current.transactions
            .groupBy {
                Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate()
            }
            .toSortedMap(compareByDescending { it })
            .map { (date, list) ->
                DayGroup(
                    date = date,
                    transactions = list.sortedByDescending { it.occurredAt },
                    expenseCents = list.filter { it.type == "EXPENSE" }.sumOf { it.amountCents },
                    incomeCents = list.filter { it.type == "INCOME" }.sumOf { it.amountCents }
                )
            }

        val query = current.searchQuery.trim()
        val visibleGroups = current.transactions
            .filter { transaction ->
                val typeMatch = current.filterType == null || transaction.type == current.filterType
                val categoryMatch = current.filterCategoryId == null ||
                    transaction.categoryId == current.filterCategoryId
                val accountMatch = current.filterAccountId == null ||
                    transaction.accountId == current.filterAccountId ||
                    transaction.toAccountId == current.filterAccountId
                if (!typeMatch || !categoryMatch || !accountMatch) return@filter false
                if (query.isEmpty()) return@filter true
                val categoryName = current.allCategories.firstOrNull {
                    it.id == transaction.categoryId
                }?.name.orEmpty()
                val accountName = current.allAccounts.firstOrNull {
                    it.id == transaction.accountId
                }?.name.orEmpty()
                transaction.merchant.contains(query, ignoreCase = true) ||
                    transaction.note.orEmpty().contains(query, ignoreCase = true) ||
                    transaction.description.orEmpty().contains(query, ignoreCase = true) ||
                    categoryName.contains(query, ignoreCase = true) ||
                    accountName.contains(query, ignoreCase = true)
            }
            .groupBy {
                Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate()
            }
            .toSortedMap(compareByDescending { it })
            .map { (date, list) ->
                DayGroup(
                    date = date,
                    transactions = list.sortedByDescending { it.occurredAt },
                    expenseCents = list.filter { it.type == "EXPENSE" }.sumOf { it.amountCents },
                    incomeCents = list.filter { it.type == "INCOME" }.sumOf { it.amountCents }
                )
            }

        _state.update {
            it.copy(
                month = _month.value,
                expenseCents = grossExpense,
                incomeCents = grossIncome,
                netExpenseCents = netExpense,
                refundCents = refundTotal,
                netExpenseByCategory = expenseByCategory,
                netExpenseByDay = expenseByDay,
                totalBudgetCents = totalBudget,
                livingExpenseCents = current.livingExpenseCents,
                dayProgress = dayProgress,
                monthProjectionCents = monthProjectionCents,
                missingMeals = missingMeals,
                categoryBudgetRows = categoryBudgetRows,
                dayGroups = dayGroups,
                visibleDayGroups = visibleGroups
            )
        }
    }

    fun accountName(id: Long?): String =
        _state.value.allAccounts.firstOrNull { it.id == id }?.name ?: ""

    fun categoryName(id: Long?): String =
        _state.value.allCategories.firstOrNull { it.id == id }?.name ?: "未分类"

    fun categoryColor(id: Long?): String? =
        _state.value.allCategories.firstOrNull { it.id == id }?.color

    fun formatMoney(cents: Long): String =
        String.format(Locale.getDefault(), "%.2f", cents / 100.0)

    fun formatMonth(month: YearMonth): String =
        month.format(DateTimeFormatter.ofPattern("yyyy 年 M 月", Locale.getDefault()))

    fun formatDate(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("M 月 d 日 E", Locale.getDefault()))

    fun formatTime(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(zone)
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))

    companion object {
        private const val PREFS_NAME = "focusbook_prefs"
        private const val KEY_ONBOARDED = "bookkeeping_onboarded"
        private const val KEY_LIVING_EXPENSE = "bookkeeping_living_expense_cents"
        private const val KEY_MEAL_DISMISSED = "bookkeeping_meal_hint_dismissed"
    }
}
