package com.example.focusreminder.ai

import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.TodoEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ContextSnapshotBuilder {

    const val DEFAULT_RECENT_LIMIT = 15
    const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L

    fun build(
        activeTab: AiContextTab?,
        nowMillis: Long,
        recentLimit: Int = DEFAULT_RECENT_LIMIT,
        transactions: List<BookTransactionEntity> = emptyList(),
        events: List<CalendarEventEntity> = emptyList(),
        todos: List<TodoEntity> = emptyList(),
        focusSummary: String = "",
        focusContextBlock: String = ""
    ): AiContextSnapshot {
        val safeLimit = recentLimit.coerceIn(1, 50)
        val windowStart = nowMillis - SEVEN_DAYS_MILLIS

        val recentTx = transactions.filter { it.occurredAt >= windowStart }
        val expenseCents = recentTx.filter { it.type.equals("EXPENSE", ignoreCase = true) }
            .sumOf { it.amountCents }
        val incomeCents = recentTx.filter { it.type.equals("INCOME", ignoreCase = true) }
            .sumOf { it.amountCents }
        val bkSummary = if (recentTx.isEmpty()) {
            "暂无流水"
        } else {
            String.format(
                Locale.US,
                "%d笔，支出%.2f，收入%.2f",
                recentTx.size,
                expenseCents / 100.0,
                incomeCents / 100.0
            )
        }

        val recentEvents = events.filter { it.startAt >= windowStart - SEVEN_DAYS_MILLIS }
        val openTodos = todos.filter { it.completedAt == null }
        val schedSummary = "日程${recentEvents.size}条，未完成待办${openTodos.size}条"

        val monitorSummary = "监控规则与拦截记录已接入本地聚合上下文"

        val txRecords: List<AiRecentRecordSummary> = transactions.map { tx ->
            val titleText = tx.merchant.takeIf { it.isNotBlank() }
                ?: tx.note?.takeIf { it.isNotBlank() }
                ?: tx.description?.takeIf { it.isNotBlank() }
                ?: "账单"
            val amountYuan = tx.amountCents / 100.0
            AiRecentRecordSummary(
                kind = "transaction",
                id = tx.id,
                title = titleText,
                detail = "${tx.type} ${String.format(Locale.US, "%.2f", amountYuan)} · ${formatTime(tx.occurredAt)}",
                timestampMillis = tx.occurredAt
            )
        }

        val evRecords: List<AiRecentRecordSummary> = events.map { ev ->
            AiRecentRecordSummary(
                kind = "calendar_event",
                id = ev.id,
                title = ev.title,
                detail = "日程 · ${formatTime(ev.startAt)}",
                timestampMillis = ev.startAt
            )
        }

        val tdRecords: List<AiRecentRecordSummary> = todos.map { td ->
            val ts = td.endAt ?: td.startAt
            val statusLabel = if (td.completedAt == null) "待办(未完成)" else "待办(已完成)"
            AiRecentRecordSummary(
                kind = "todo",
                id = td.id,
                title = td.title,
                detail = "$statusLabel · ${formatTime(ts)}",
                timestampMillis = ts
            )
        }

        val combinedRecent = (txRecords + evRecords + tdRecords)
            .sortedByDescending { it.timestampMillis }
            .take(safeLimit)

        return AiContextSnapshot(
            activeTab = activeTab,
            generatedAtMillis = nowMillis,
            recentRecords = combinedRecent,
            bookkeeping7dSummary = bkSummary,
            monitor7dSummary = monitorSummary,
            schedule7dSummary = schedSummary,
            focus7dSummary = focusSummary,
            focusContextBlock = focusContextBlock
        )
    }

    private fun formatTime(millis: Long): String {
        val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.US)
        return sdf.format(Date(millis))
    }
}
