package com.example.focusreminder.ai

import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.TodoEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

class AiProposalExecutor(
    private val onCreateTransaction: suspend (
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?
    ) -> Long,
    private val onUpdateTransaction: suspend (
        id: Long,
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?
    ) -> Boolean,
    private val onLoadTransactionById: suspend (Long) -> BookTransactionEntity?,
    private val onSaveEvent: suspend (CalendarEventInput) -> Long,
    private val onLoadEventById: suspend (Long) -> CalendarEventEntity?,
    private val onCreateTodo: suspend (TodoEntity) -> Long,
    private val onLoadAccounts: suspend () -> List<BookAccountEntity>,
    private val onLoadCategories: suspend () -> List<BookCategoryEntity>,
    private val onNavigateAllowedRoute: (String) -> Unit
) {
    suspend fun applyProposal(proposal: AiProposalItem, nowMillis: Long): Result<String> {
        return when (proposal.action) {
            AiProposalAction.CREATE -> applyCreate(proposal, nowMillis)
            AiProposalAction.UPDATE -> applyUpdate(proposal, nowMillis)
        }
    }

    fun navigateIfAllowed(target: AiNavigationTarget?): Boolean {
        val route = target?.route?.trim().orEmpty()
        if (!AiPromptBuilder.isAllowedNavigationRoute(route)) return false
        onNavigateAllowedRoute(route)
        return true
    }

    private fun yuanToCents(amount: Double): Long {
        return BigDecimal.valueOf(amount)
            .multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    private suspend fun applyCreate(proposal: AiProposalItem, nowMillis: Long): Result<String> {
        return when (proposal.entityType) {
            AiProposalEntityType.TRANSACTION -> {
                val amt = proposal.amount ?: return Result.failure(IllegalArgumentException("缺少记账金额"))
                if (!amt.isFinite() || amt <= 0.0) {
                    return Result.failure(IllegalArgumentException("记账金额必须大于 0"))
                }
                val cents = yuanToCents(amt)
                if (cents <= 0L) {
                    return Result.failure(IllegalArgumentException("记账金额必须大于 0"))
                }
                val accounts = onLoadAccounts()
                val categories = onLoadCategories()
                val matchedAccount = accounts.firstOrNull {
                    !proposal.accountName.isNullOrBlank() &&
                        it.name.equals(proposal.accountName, ignoreCase = true)
                } ?: accounts.firstOrNull()

                val matchedCategory = categories.firstOrNull {
                    !proposal.categoryName.isNullOrBlank() &&
                        it.name.equals(proposal.categoryName, ignoreCase = true)
                } ?: categories.firstOrNull()

                val normalizedType = if (proposal.txType.equals("INCOME", ignoreCase = true)) {
                    "INCOME"
                } else {
                    "EXPENSE"
                }
                val titleText = proposal.title.trim()
                val id = onCreateTransaction(
                    normalizedType,
                    cents,
                    proposal.startMillis ?: nowMillis,
                    matchedAccount?.id,
                    matchedCategory?.id,
                    titleText,
                    proposal.notes
                )
                val label = titleText.ifBlank { matchedCategory?.name ?: "账单" }
                Result.success("已新建记账 #$id（$label ${String.format(Locale.US, "%.2f", cents / 100.0)}）")
            }

            AiProposalEntityType.CALENDAR_EVENT -> {
                val title = proposal.title.trim()
                if (title.isEmpty()) return Result.failure(IllegalArgumentException("缺少日程标题"))
                val start = proposal.startMillis ?: nowMillis
                val end = (proposal.endMillis ?: (start + 60L * 60L * 1000L)).coerceAtLeast(start + 15L * 60L * 1000L)
                val id = onSaveEvent(
                    CalendarEventInput(
                        allDay = false,
                        title = title,
                        startAt = start,
                        endAt = end,
                        location = "",
                        notes = proposal.notes.orEmpty(),
                        categoryId = null,
                        reminderOffsetMinutes = null
                    )
                )
                Result.success("已新建日程 #$id：$title")
            }

            AiProposalEntityType.TODO,
            AiProposalEntityType.REMINDER,
            AiProposalEntityType.ASSIGNMENT -> {
                val title = proposal.title.trim()
                if (title.isEmpty()) return Result.failure(IllegalArgumentException("缺少待办标题"))
                val entity = TodoEntity(
                    title = title,
                    notes = proposal.notes,
                    startAt = proposal.startMillis ?: nowMillis,
                    endAt = proposal.endMillis,
                    createdAt = nowMillis
                )
                val id = onCreateTodo(entity)
                Result.success("已新建待办 #$id：$title")
            }
        }
    }

    private suspend fun applyUpdate(proposal: AiProposalItem, nowMillis: Long): Result<String> {
        val targetId = proposal.targetId ?: return Result.failure(IllegalArgumentException("缺少目标记录 ID"))
        return when (proposal.entityType) {
            AiProposalEntityType.TRANSACTION -> {
                val existing = onLoadTransactionById(targetId)
                    ?: return Result.failure(IllegalArgumentException("未找到记账 #$targetId"))
                val categories = onLoadCategories()
                val matchedCategoryId = proposal.categoryName?.let { name ->
                    categories.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                } ?: existing.categoryId

                val newCents = proposal.amount?.takeIf { it.isFinite() && it > 0.0 }?.let { yuanToCents(it) }
                    ?: existing.amountCents
                val newType = proposal.txType?.takeIf {
                    it.equals("EXPENSE", ignoreCase = true) ||
                        it.equals("INCOME", ignoreCase = true) ||
                        it.equals("TRANSFER", ignoreCase = true)
                }?.uppercase() ?: existing.type
                val newMerchant = proposal.title.takeIf { it.isNotBlank() } ?: existing.merchant
                val newNote = proposal.notes ?: existing.note
                val newOccurredAt = proposal.startMillis ?: existing.occurredAt

                val ok = onUpdateTransaction(
                    targetId,
                    newType,
                    newCents,
                    newOccurredAt,
                    existing.accountId,
                    existing.toAccountId,
                    matchedCategoryId,
                    newMerchant,
                    newNote
                )
                if (ok) Result.success("已更新记账 #$targetId")
                else Result.failure(IllegalStateException("更新记账 #$targetId 失败"))
            }

            AiProposalEntityType.CALENDAR_EVENT -> {
                val existing = onLoadEventById(targetId)
                    ?: return Result.failure(IllegalArgumentException("未找到日程 #$targetId"))
                val newStart = proposal.startMillis ?: existing.startAt
                val newEnd = proposal.endMillis ?: existing.endAt.coerceAtLeast(newStart + 15L * 60L * 1000L)
                val newTitle = proposal.title.takeIf { it.isNotBlank() } ?: existing.title
                val newNotes = proposal.notes ?: existing.notes.orEmpty()

                onSaveEvent(
                    CalendarEventInput(
                        id = existing.id,
                        title = newTitle,
                        allDay = existing.allDay,
                        startAt = newStart,
                        endAt = newEnd,
                        location = existing.location.orEmpty(),
                        notes = newNotes,
                        categoryId = existing.categoryId,
                        reminderOffsetMinutes = null,
                        strongReminderEnabled = existing.strongReminderEnabled,
                        strongReminderColor = existing.strongReminderColor
                    )
                )
                Result.success("已更新日程 #$targetId")
            }

            else -> Result.failure(IllegalArgumentException("暂不支持修改该类型记录"))
        }
    }
}
