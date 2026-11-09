package com.example.focusreminder.core.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookBudgetEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookImportBatchEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarCompletionLogEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarReminderEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.FocusBookDatabase
import com.example.focusreminder.core.database.FocusDailyUsageEntity
import com.example.focusreminder.core.database.FocusMonthlyAggEntity
import com.example.focusreminder.core.database.FocusRuleEntity
import com.example.focusreminder.core.database.FocusSegmentEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import com.example.focusreminder.core.database.TodoEntity
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BackupPayload(
    val schemaVersion: Int? = null,
    val exportedAt: Long? = null,
    val appVersion: String? = null,
    val focusRules: List<FocusRuleEntity>? = null,
    val focusSegments: List<FocusSegmentEntity>? = null,
    val focusDaily: List<FocusDailyUsageEntity>? = null,
    val focusMonthly: List<FocusMonthlyAggEntity>? = null,
    val bookAccounts: List<BookAccountEntity>? = null,
    val bookCategories: List<BookCategoryEntity>? = null,
    val bookTransactions: List<BookTransactionEntity>? = null,
    val bookBudgets: List<BookBudgetEntity>? = null,
    val bookImportBatches: List<BookImportBatchEntity>? = null,
    val calendarCategories: List<CalendarCategoryEntity>? = null,
    val calendarEvents: List<CalendarEventEntity>? = null,
    val calendarTasks: List<CalendarTaskEntity>? = null,
    val calendarReminders: List<CalendarReminderEntity>? = null,
    val calendarCompletionLogs: List<CalendarCompletionLogEntity>? = null,
    val reminderItems: List<ReminderItemEntity>? = null,
    val reminderOccurrences: List<ReminderOccurrenceEntity>? = null,
    val todoItems: List<TodoEntity>? = null
)

data class BackupImportResult(
    val focusRules: Int,
    val focusSegments: Int,
    val bookTransactions: Int,
    val bookAccounts: Int,
    val calendarEvents: Int,
    val calendarTasks: Int,
    val reminderItems: Int = 0,
    val todoItems: Int = 0
)

class BackupFormatException(message: String) : Exception(message)

class BackupRepository(
    private val context: Context,
    private val database: FocusBookDatabase
) {
    private val gson = GsonBuilder()
        .serializeNulls()
        .create()

    suspend fun buildBackupJson(): String = withContext(Dispatchers.IO) {
        val payload = BackupPayload(
            schemaVersion = SCHEMA_VERSION,
            exportedAt = System.currentTimeMillis(),
            appVersion = appVersion(),
            focusRules = database.focusRuleDao().loadAllBackup(),
            focusSegments = database.focusStatsDao().loadAllSegmentsBackup(),
            focusDaily = database.focusStatsDao().loadAllDailyBackup(),
            focusMonthly = database.focusStatsDao().loadAllMonthlyBackup(),
            bookAccounts = database.bookAccountDao().loadAllBackup(),
            bookCategories = database.bookCategoryDao().loadAllBackup(),
            bookTransactions = database.bookTransactionDao().loadAllBackup(),
            bookBudgets = database.bookBudgetDao().loadAllBackup(),
            bookImportBatches = database.bookImportBatchDao().loadAllBackup(),
            calendarCategories = database.calendarCategoryDao().loadAllBackup(),
            calendarEvents = database.calendarEventDao().loadAllBackup(),
            calendarTasks = database.calendarTaskDao().loadAllBackup(),
            calendarReminders = database.calendarReminderDao().loadAllBackup(),
            calendarCompletionLogs = database.calendarCompletionLogDao().loadAllBackup(),
            reminderItems = database.reminderItemDao().loadAllBackup(),
            reminderOccurrences = database.reminderOccurrenceDao().loadAllBackup(),
            todoItems = database.todoDao().loadAllBackup()
        )
        gson.toJson(payload)
    }

    suspend fun buildTransactionsCsv(): String = withContext(Dispatchers.IO) {
        val accounts = database.bookAccountDao().loadAllBackup().associateBy { it.id }
        val categories = database.bookCategoryDao().loadAllBackup().associateBy { it.id }
        val transactions = database.bookTransactionDao().loadAllBackup()
            .sortedBy { it.occurredAt }
        val zone = ZoneId.systemDefault()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        val builder = StringBuilder()
        builder.append('\uFEFF')
        builder.append(
            "时间,类型,金额(元),账户,目标账户,分类,商户,描述,备注,来源,交易单号,导入批次\r\n"
        )
        transactions.forEach { transaction ->
            val date = Instant.ofEpochMilli(transaction.occurredAt)
                .atZone(zone)
                .format(formatter)
            builder.append(csv(date)).append(',')
            builder.append(csv(typeLabel(transaction.type))).append(',')
            builder.append(csv(money(transaction.amountCents))).append(',')
            builder.append(csv(accounts[transaction.accountId]?.name.orEmpty())).append(',')
            builder.append(csv(accounts[transaction.toAccountId]?.name.orEmpty())).append(',')
            builder.append(csv(categories[transaction.categoryId]?.name.orEmpty())).append(',')
            builder.append(csv(transaction.merchant)).append(',')
            builder.append(csv(transaction.description)).append(',')
            builder.append(csv(transaction.note)).append(',')
            builder.append(csv(transaction.source)).append(',')
            builder.append(csv(transaction.externalId)).append(',')
            builder.append(csv(transaction.importBatchId))
            builder.append("\r\n")
        }
        builder.toString()
    }

    suspend fun buildBackupZip(): ByteArray = withContext(Dispatchers.IO) {
        val json = buildBackupJson()
        val csv = buildTransactionsCsv()
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("focusbook-backup.json"))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("账单流水.csv"))
            zip.write(csv.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        output.toByteArray()
    }

    suspend fun importJson(text: String): BackupImportResult = withContext(Dispatchers.IO) {
        val payload = runCatching { gson.fromJson(text, BackupPayload::class.java) }
            .getOrElse { throw BackupFormatException("备份文件不是有效的 JSON") }
            ?: throw BackupFormatException("备份文件为空")
        if (payload.schemaVersion != SCHEMA_VERSION) {
            throw BackupFormatException(
                "不支持的备份版本：${payload.schemaVersion ?: "未知"}，当前支持 $SCHEMA_VERSION"
            )
        }

        val focusRules = normalizeFocusRules(payload, text)
        val focusSegments = payload.focusSegments.orEmpty()
        val focusDaily = payload.focusDaily.orEmpty()
        val focusMonthly = payload.focusMonthly.orEmpty()
        val bookAccounts = payload.bookAccounts.orEmpty()
        val bookCategories = payload.bookCategories.orEmpty()
        val bookTransactions = payload.bookTransactions.orEmpty()
        val bookBudgets = payload.bookBudgets.orEmpty()
        val bookImportBatches = payload.bookImportBatches.orEmpty()
        val calendarCategories = payload.calendarCategories.orEmpty()
        val calendarEvents = payload.calendarEvents.orEmpty()
        val calendarTasks = payload.calendarTasks.orEmpty()
        val calendarReminders = payload.calendarReminders.orEmpty()
        val calendarCompletionLogs = payload.calendarCompletionLogs.orEmpty()
        val reminderItems = payload.reminderItems.orEmpty()
        val reminderOccurrences = payload.reminderOccurrences.orEmpty()
        // 旧备份没有 todoItems（null）：保持本机代办不动，避免旧备份"恢复"时误清空。
        val todoItems = payload.todoItems

        database.withTransaction {
            database.focusRuleDao().deleteAll()
            database.focusRuleDao().insertAllBackup(focusRules)
            database.focusStatsDao().deleteAllSegments()
            database.focusStatsDao().insertSegmentsBackup(focusSegments)
            database.focusStatsDao().deleteAllDaily()
            database.focusStatsDao().upsertDaily(focusDaily)
            database.focusStatsDao().deleteAllMonthly()
            database.focusStatsDao().upsertMonthly(focusMonthly)

            database.bookTransactionDao().deleteAll()
            database.bookBudgetDao().deleteAll()
            database.bookImportBatchDao().deleteAll()
            database.bookCategoryDao().deleteAll()
            database.bookAccountDao().deleteAll()
            database.bookAccountDao().insertAllBackup(bookAccounts)
            database.bookCategoryDao().insertAllBackup(bookCategories)
            database.bookTransactionDao().insertAllBackup(bookTransactions)
            database.bookBudgetDao().insertAllBackup(bookBudgets)
            database.bookImportBatchDao().insertAllBackup(bookImportBatches)

            database.calendarReminderDao().deleteAll()
            database.calendarCompletionLogDao().deleteAll()
            database.reminderOccurrenceDao().deleteAll()
            database.reminderItemDao().deleteAll()
            database.calendarTaskDao().deleteAll()
            database.calendarEventDao().deleteAll()
            database.calendarCategoryDao().deleteAll()
            database.calendarCategoryDao().insertAllBackup(calendarCategories)
            database.calendarEventDao().insertAllBackup(calendarEvents)
            database.calendarTaskDao().insertAllBackup(calendarTasks)
            database.calendarReminderDao().insertAllBackup(calendarReminders)
            database.calendarCompletionLogDao().insertAllBackup(calendarCompletionLogs)
            database.reminderItemDao().insertAllBackup(reminderItems)
            database.reminderOccurrenceDao().insertAllBackup(reminderOccurrences)
            if (todoItems != null) {
                database.todoDao().deleteAll()
                database.todoDao().insertAllBackup(todoItems)
            }
        }

        BackupImportResult(
            focusRules = focusRules.size,
            focusSegments = focusSegments.size,
            bookTransactions = bookTransactions.size,
            bookAccounts = bookAccounts.size,
            calendarEvents = calendarEvents.size,
            calendarTasks = calendarTasks.size,
            reminderItems = reminderItems.size,
            todoItems = todoItems?.size ?: 0
        )
    }

    private fun normalizeFocusRules(
        payload: BackupPayload,
        rawText: String
    ): List<FocusRuleEntity> {
        val rawById = runCatching {
            gson.fromJson(rawText, JsonObject::class.java)
                ?.getAsJsonArray("focusRules")
                ?.mapNotNull { it.asJsonObject }
                ?.associateBy { it.get("id")?.asLong ?: -1L }
        }.getOrNull().orEmpty()
        return payload.focusRules.orEmpty().map { rule ->
            val raw = rawById[rule.id]
            rule.copy(
                notificationSticky = if (raw?.has("notificationSticky") == true) {
                    rule.notificationSticky
                } else {
                    true
                },
                swipeSnoozeMinutes = if (raw?.has("swipeSnoozeMinutes") == true) {
                    rule.swipeSnoozeMinutes.coerceAtLeast(1)
                } else {
                    10
                }
            )
        }
    }

    private fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun typeLabel(type: String): String = when (type) {
        "EXPENSE" -> "支出"
        "INCOME" -> "收入"
        "TRANSFER" -> "转账"
        else -> type
    }

    private fun money(cents: Long): String =
        String.format(Locale.US, "%.2f", cents / 100.0)

    private fun csv(value: Any?): String {
        val text = value?.toString().orEmpty()
        return if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + text.replace("\"", "\"\"") + "\""
        } else {
            text
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
