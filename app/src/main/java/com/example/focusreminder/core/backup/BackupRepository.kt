package com.example.focusreminder.core.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.focusreminder.bookkeeping.attachments.AttachmentPolicy
import com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookBudgetEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookImportBatchEntity
import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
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
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainNodeEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import com.example.focusreminder.core.database.TodoEntity
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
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
    /** v2.9.17：附件行随备份走；附件文件本体只进 ZIP（attachments/ 条目）。 */
    val bookAttachments: List<BookTransactionAttachmentEntity>? = null,
    val bookBudgets: List<BookBudgetEntity>? = null,
    val bookImportBatches: List<BookImportBatchEntity>? = null,
    val calendarCategories: List<CalendarCategoryEntity>? = null,
    val calendarEvents: List<CalendarEventEntity>? = null,
    val calendarTasks: List<CalendarTaskEntity>? = null,
    val calendarReminders: List<CalendarReminderEntity>? = null,
    val calendarCompletionLogs: List<CalendarCompletionLogEntity>? = null,
    val reminderItems: List<ReminderItemEntity>? = null,
    val reminderOccurrences: List<ReminderOccurrenceEntity>? = null,
    val todoItems: List<TodoEntity>? = null,
    val assignments: List<AssignmentEntity>? = null,
    val focusTimerSessions: List<FocusTimerSessionEntity>? = null,
    val focusChains: List<FocusChainEntity>? = null,
    val focusChainNodes: List<FocusChainNodeEntity>? = null,
    val focusChainPrecedents: List<FocusChainPrecedentEntity>? = null,
    val focusCheckinGoals: List<FocusCheckinGoalEntity>? = null
)

data class BackupImportResult(
    val focusRules: Int,
    val focusSegments: Int,
    val bookTransactions: Int,
    val bookAccounts: Int,
    val calendarEvents: Int,
    val calendarTasks: Int,
    val reminderItems: Int = 0,
    val todoItems: Int = 0,
    val assignments: Int = 0,
    val bookAttachments: Int = 0,
    val focusTimerSessions: Int = 0
)

class BackupFormatException(message: String) : Exception(message)

class BackupRepository(
    private val context: Context,
    private val database: FocusBookDatabase
) {
    private val gson = GsonBuilder()
        .serializeNulls()
        .create()

    suspend fun writeBackupJsonTo(output: OutputStream): Unit = withContext(Dispatchers.IO) {
        // gson.toJson(payload, Appendable) 边序列化边写，不落地完整 JSON 字符串；
        // payload 对象本身仍在内存，但省掉 String + bytes 两份拷贝。
        val writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
        gson.toJson(buildPayload(), writer)
        writer.flush()
    }

    private suspend fun buildPayload(): BackupPayload = BackupPayload(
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
        bookAttachments = database.bookTransactionAttachmentDao().loadAllBackup(),
        bookBudgets = database.bookBudgetDao().loadAllBackup(),
        bookImportBatches = database.bookImportBatchDao().loadAllBackup(),
        calendarCategories = database.calendarCategoryDao().loadAllBackup(),
        calendarEvents = database.calendarEventDao().loadAllBackup(),
        calendarTasks = database.calendarTaskDao().loadAllBackup(),
        calendarReminders = database.calendarReminderDao().loadAllBackup(),
        calendarCompletionLogs = database.calendarCompletionLogDao().loadAllBackup(),
        reminderItems = database.reminderItemDao().loadAllBackup(),
        reminderOccurrences = database.reminderOccurrenceDao().loadAllBackup(),
        todoItems = database.todoDao().loadAllBackup(),
        assignments = database.assignmentDao().loadAllBackup(),
        focusTimerSessions = database.focusTimerSessionDao().loadAllBackup(),
        focusChains = database.focusChainDao().loadAllChains(),
        focusChainNodes = database.focusChainDao().loadAllNodesBackup(),
        focusChainPrecedents = database.focusChainDao().loadAllPrecedentsBackup(),
        focusCheckinGoals = database.focusChainDao().loadAllCheckinGoalsBackup()
    )

    suspend fun writeTransactionsCsvTo(output: OutputStream): Unit = withContext(Dispatchers.IO) {
        val accounts = database.bookAccountDao().loadAllBackup().associateBy { it.id }
        val categories = database.bookCategoryDao().loadAllBackup().associateBy { it.id }
        val transactions = database.bookTransactionDao().loadAllBackup()
            .sortedBy { it.occurredAt }
        val zone = ZoneId.systemDefault()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        val writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
        writer.write("\uFEFF")
        writer.write(
            "时间,类型,金额(元),账户,目标账户,分类,商户,描述,备注,来源,交易单号,导入批次\r\n"
        )
        transactions.forEach { transaction ->
            val date = Instant.ofEpochMilli(transaction.occurredAt)
                .atZone(zone)
                .format(formatter)
            writer.write(csv(date))
            writer.write(",")
            writer.write(csv(typeLabel(transaction.type)))
            writer.write(",")
            writer.write(csv(money(transaction.amountCents)))
            writer.write(",")
            writer.write(csv(accounts[transaction.accountId]?.name.orEmpty()))
            writer.write(",")
            writer.write(csv(accounts[transaction.toAccountId]?.name.orEmpty()))
            writer.write(",")
            writer.write(csv(categories[transaction.categoryId]?.name.orEmpty()))
            writer.write(",")
            writer.write(csv(transaction.merchant))
            writer.write(",")
            writer.write(csv(transaction.description))
            writer.write(",")
            writer.write(csv(transaction.note))
            writer.write(",")
            writer.write(csv(transaction.source))
            writer.write(",")
            writer.write(csv(transaction.externalId))
            writer.write(",")
            writer.write(csv(transaction.importBatchId))
            writer.write("\r\n")
        }
        writer.flush()
    }

    suspend fun writeBackupZip(output: OutputStream): Unit = withContext(Dispatchers.IO) {
        // 流式写 ZIP：JSON/CSV 逐段直接进 zip 流，不再同时持有 json+csv+zip 三份字节。
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("focusbook-backup.json"))
            writeBackupJsonTo(zip)
            zip.closeEntry()
            // 条目名用 ASCII：部分解压工具按本地码表读非 UTF-8 条目名会乱码。
            zip.putNextEntry(ZipEntry("transactions.csv"))
            writeTransactionsCsvTo(zip)
            zip.closeEntry()
            // v2.9.17：附件文件本体跟在 JSON/CSV 后（JSON payload 已含附件行）。
            val dir = File(context.filesDir, BookkeepingAttachmentStore.DIR_NAME)
            dir.listFiles()?.sortedBy { it.name }?.forEach { file ->
                if (!file.isFile) return@forEach
                zip.putNextEntry(ZipEntry(AttachmentPolicy.backupEntryNameFor(file.name)))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    suspend fun importJson(text: String): BackupImportResult = withContext(Dispatchers.IO) {
        val payload = runCatching { gson.fromJson(text, BackupPayload::class.java) }
            .getOrElse { throw BackupFormatException("备份文件不是有效的 JSON") }
            ?: throw BackupFormatException("备份文件为空")
        if (payload.schemaVersion !in SUPPORTED_SCHEMA_VERSIONS) {
            throw BackupFormatException(
                "不支持的备份版本：${payload.schemaVersion ?: "未知"}，当前支持 $SUPPORTED_SCHEMA_VERSIONS"
            )
        }

        val focusRules = normalizeFocusRules(payload, text)
        val focusSegments = payload.focusSegments.orEmpty()
        val focusDaily = payload.focusDaily.orEmpty()
        val focusMonthly = payload.focusMonthly.orEmpty()
        val bookAccounts = payload.bookAccounts.orEmpty()
        val bookCategories = payload.bookCategories.orEmpty()
        val bookTransactions = payload.bookTransactions.orEmpty()
        // v2.9.17：旧备份（schema 1）没有该字段 → 空表随流水一起清，不会留孤儿行。
        val bookAttachments = payload.bookAttachments.orEmpty()
        val bookBudgets = payload.bookBudgets.orEmpty()
        val bookImportBatches = payload.bookImportBatches.orEmpty()
        val calendarCategories = payload.calendarCategories.orEmpty()
        val calendarEvents = payload.calendarEvents.orEmpty()
        val calendarTasks = payload.calendarTasks.orEmpty()
        val calendarReminders = payload.calendarReminders.orEmpty()
        val calendarCompletionLogs = payload.calendarCompletionLogs.orEmpty()
        val reminderItems = payload.reminderItems.orEmpty()
        val reminderOccurrences = payload.reminderOccurrences.orEmpty()
        // 旧备份没有 todoItems（null）：保持本机待办不动，避免旧备份"恢复"时误清空。
        val todoItems = payload.todoItems
        // 旧备份没有 assignments（null）：同样保持本机作业不动。
        val assignments = payload.assignments
        // v2.15.0 / v2.18.0 专注计时五表：旧备份缺失（null）时保持本机数据不动。
        val focusTimerSessions = payload.focusTimerSessions
        val focusChains = payload.focusChains?.let { normalizeFocusChains(it) }
        val focusChainNodes = payload.focusChainNodes
        val focusChainPrecedents = payload.focusChainPrecedents
        val focusCheckinGoals = payload.focusCheckinGoals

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
            database.bookTransactionAttachmentDao().deleteAll()
            database.bookTransactionAttachmentDao().insertAllBackup(bookAttachments)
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
            if (assignments != null) {
                database.assignmentDao().deleteAll()
                database.assignmentDao().insertAllBackup(assignments)
            }
            if (focusTimerSessions != null) {
                database.focusTimerSessionDao().deleteAll()
                database.focusTimerSessionDao().insertAllBackup(focusTimerSessions)
            }
            if (focusChains != null) {
                database.focusChainDao().deleteAllChains()
                database.focusChainDao().insertAllChainsBackup(focusChains)
            }
            if (focusChainNodes != null) {
                database.focusChainDao().deleteAllNodes()
                database.focusChainDao().insertAllNodesBackup(focusChainNodes)
            }
            if (focusChainPrecedents != null) {
                database.focusChainDao().deleteAllPrecedents()
                database.focusChainDao().insertAllPrecedentsBackup(focusChainPrecedents)
            }
            if (focusCheckinGoals != null) {
                database.focusChainDao().deleteAllCheckinGoals()
                database.focusChainDao().insertAllCheckinGoalsBackup(focusCheckinGoals)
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
            todoItems = todoItems?.size ?: 0,
            assignments = assignments?.size ?: 0,
            bookAttachments = bookAttachments.size,
            focusTimerSessions = focusTimerSessions?.size ?: 0
        )
    }

    /**
     * v2.9.17：从 ZIP 备份恢复（focusbook-backup.json + 附件文件）。
     * 附件文件先解到缓存目录，JSON 导入成功后再整体换入 attachments/，
     * 保证 JSON 解析失败时本机附件目录不被破坏。
     */
    suspend fun restoreFromZip(input: InputStream): BackupImportResult = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "restore_attachments")
        tempDir.deleteRecursively()
        tempDir.mkdirs()
        try {
            var jsonText: String? = null
            var attachmentCount = 0
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name == AttachmentPolicy.BACKUP_JSON_ENTRY -> {
                            jsonText = readTextLimited(zip)
                        }

                        AttachmentPolicy.isBackupAttachmentEntry(name) -> {
                            val fileName = AttachmentPolicy.attachmentFileNameFromEntry(name)
                            if (fileName != null) {
                                File(tempDir, fileName).outputStream().use { zip.copyTo(it) }
                                attachmentCount++
                            }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            val text = jsonText
                ?: throw BackupFormatException("ZIP 中缺少 ${AttachmentPolicy.BACKUP_JSON_ENTRY}")
            val result = importJson(text)
            // JSON 导入成功后才动附件目录：清空 → 换入备份里的文件。
            val dir = File(context.filesDir, BookkeepingAttachmentStore.DIR_NAME).apply { mkdirs() }
            dir.listFiles()?.forEach { runCatching { it.delete() } }
            tempDir.listFiles()?.forEach { file ->
                runCatching { file.copyTo(File(dir, file.name), overwrite = true) }
            }
            result.copy(bookAttachments = attachmentCount)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /** ZIP 里的 JSON 也不设防地读，但同样限长，避免超大条目撑爆内存。 */
    private fun readTextLimited(input: InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_JSON_ENTRY_BYTES) error("备份 JSON 过大")
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    /** 兼容旧版备份缺少 focus_chain.status（Gson 可能注入 null），并保证最多 1 条活跃链。 */
    private fun normalizeFocusChains(items: List<FocusChainEntity>): List<FocusChainEntity> {
        fun safeStatus(raw: String?): String = when (raw?.trim()?.uppercase(Locale.ROOT)) {
            FocusChainEntity.STATUS_COMPLETED -> FocusChainEntity.STATUS_COMPLETED
            FocusChainEntity.STATUS_ABANDONED -> FocusChainEntity.STATUS_ABANDONED
            else -> FocusChainEntity.STATUS_ACTIVE
        }
        var seenActive = false
        val now = System.currentTimeMillis()
        return items.map { chain ->
            val st = safeStatus(chain.status)
            if (st == FocusChainEntity.STATUS_ACTIVE) {
                if (!seenActive) {
                    seenActive = true
                    chain.copy(status = FocusChainEntity.STATUS_ACTIVE)
                } else {
                    chain.copy(
                        status = FocusChainEntity.STATUS_COMPLETED,
                        archivedAt = chain.archivedAt ?: now
                    )
                }
            } else {
                chain.copy(status = st)
            }
        }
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
        /** v2.9.17 起为 2（新增记账附件表）；仍接受 v1 旧备份（无附件字段，随流水清空）。 */
        const val SCHEMA_VERSION = 2
        val SUPPORTED_SCHEMA_VERSIONS = setOf(1, 2)
        private const val MAX_JSON_ENTRY_BYTES = 50L * 1024 * 1024
    }
}
