package com.example.focusreminder.bookkeeping.data

import com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore
import com.example.focusreminder.bookkeeping.importing.BillParseResult
import com.example.focusreminder.bookkeeping.importing.ImportOutcome
import com.example.focusreminder.bookkeeping.importing.ImportPreview
import com.example.focusreminder.bookkeeping.importing.ParsedBillRow
import com.example.focusreminder.core.database.BookAccountDao
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookBudgetDao
import com.example.focusreminder.core.database.BookBudgetEntity
import com.example.focusreminder.core.database.BookCategoryDao
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookImportBatchDao
import com.example.focusreminder.core.database.BookImportBatchEntity
import com.example.focusreminder.core.database.BookTransactionDao
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.FocusBookDatabase
import androidx.room.withTransaction
import android.util.Log
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class OcrSaveResult(
    val inserted: Boolean,
    val duplicate: Boolean
)

class BookkeepingRepository(
    private val database: FocusBookDatabase,
    private val accountDao: BookAccountDao,
    private val categoryDao: BookCategoryDao,
    private val transactionDao: BookTransactionDao,
    private val budgetDao: BookBudgetDao,
    private val importBatchDao: BookImportBatchDao,
    /** v2.9.17 记账附件（行+文件统一在这里删）。 */
    private val attachmentStore: BookkeepingAttachmentStore? = null
) {
    val accounts: Flow<List<BookAccountEntity>> = accountDao.observeAll()
    val allAccounts: Flow<List<BookAccountEntity>> = accountDao.observeAllIncludingArchived()
    val categories: Flow<List<BookCategoryEntity>> = categoryDao.observeAll()
    val allCategories: Flow<List<BookCategoryEntity>> = categoryDao.observeAllIncludingArchived()
    val budgets: Flow<List<BookBudgetEntity>> = budgetDao.observeAll()

    fun observeTransactions(startAt: Long, endAt: Long): Flow<List<BookTransactionEntity>> =
        transactionDao.observeBetween(startAt, endAt)

    suspend fun loadTransactions(startAt: Long, endAt: Long): List<BookTransactionEntity> =
        transactionDao.loadBetween(startAt, endAt)

    suspend fun findTransaction(id: Long): BookTransactionEntity? =
        transactionDao.findById(id)

    suspend fun loadAccounts(): List<BookAccountEntity> = accountDao.loadAll()

    suspend fun loadCategories(): List<BookCategoryEntity> = categoryDao.loadAll()

    suspend fun loadBudgets(): List<BookBudgetEntity> = budgetDao.loadAll()

    suspend fun ensureSeeded() {
        val now = System.currentTimeMillis()
        if (accountDao.count() == 0) {
            accountDao.insertAll(
                listOf(
                    account("微信", "WECHAT", 0, now),
                    account("支付宝", "ALIPAY", 1, now),
                    account("银行卡", "BANK", 2, now),
                    account("现金", "CASH", 3, now),
                    account("校园卡", "CAMPUS_CARD", 4, now)
                )
            )
        }
        if (categoryDao.count() == 0) {
            val expense = listOf(
                "餐饮", "交通", "购物", "居住", "生活缴费", "娱乐",
                "医疗", "教育", "数码", "旅行", "人情", "其他"
            )
            val income = listOf("工资", "奖金", "理财", "红包", "退款", "其他")
            val categories = mutableListOf<BookCategoryEntity>()
            expense.forEachIndexed { index, name ->
                categories += category(name, "EXPENSE", index, now)
            }
            income.forEachIndexed { index, name ->
                categories += category(name, "INCOME", index, now)
            }
            categoryDao.insertAll(categories)
        }
        Log.d(
            "Bookkeeping",
            "seed accounts=${accountDao.count()} categories=${categoryDao.count()}"
        )
    }

    suspend fun addManualTransaction(
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        toAccountId: Long? = null,
        categoryId: Long? = null,
        merchant: String = "",
        description: String? = null,
        note: String? = null,
        mealTag: String? = null
    ): Long {
        require(amountCents > 0L) { "金额必须大于 0" }
        require(type in setOf("EXPENSE", "INCOME", "TRANSFER")) { "不支持的交易类型" }
        if (type == "TRANSFER") {
            require(toAccountId != null && toAccountId != accountId) { "转账需要不同的转出/转入账户" }
        }
        val now = System.currentTimeMillis()
        return transactionDao.insert(
            BookTransactionEntity(
                type = type,
                amountCents = amountCents,
                occurredAt = occurredAt,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = if (type == "TRANSFER") null else categoryId,
                merchant = merchant.trim(),
                description = description?.trim()?.ifBlank { null },
                note = note?.trim()?.ifBlank { null },
                source = "MANUAL",
                dedupKey = "MANUAL:" + UUID.randomUUID().toString(),
                matchStatus = "NONE",
                mealTag = if (type == "EXPENSE") mealTag else null,
                createdAt = now,
                updatedAt = now,
                syncId = UUID.randomUUID().toString()
            )
        )
    }

    suspend fun deleteTransaction(id: Long) {
        val transaction = transactionDao.findById(id) ?: return
        // v2.9.17：附件文件与行随流水一起清（导入批次删除不经过这里，批次流水无附件）
        attachmentStore?.deleteForTransactions(listOf(id))
        transactionDao.delete(transaction)
    }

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
    ): Boolean {
        val existing = transactionDao.findById(id) ?: return false
        require(amountCents > 0L) { "金额必须大于 0" }
        require(type in setOf("EXPENSE", "INCOME", "TRANSFER")) { "不支持的交易类型" }
        if (type == "TRANSFER") {
            require(toAccountId != null && toAccountId != accountId) { "转账需要不同的转出/转入账户" }
        }
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            type = type,
            amountCents = amountCents,
            occurredAt = occurredAt,
            accountId = accountId,
            toAccountId = if (type == "TRANSFER") toAccountId else null,
            categoryId = if (type == "TRANSFER") null else categoryId,
            merchant = merchant.trim(),
            note = note?.trim()?.ifBlank { null },
            refundOfTransactionId = if (type == "INCOME") {
                existing.refundOfTransactionId
            } else {
                null
            },
            matchStatus = if (type == "INCOME") existing.matchStatus else "NONE",
            mealTag = if (type == "EXPENSE") mealTag else null,
            updatedAt = now
        )
        transactionDao.update(updated)
        return true
    }

    suspend fun deleteTransactions(ids: List<Long>) {
        if (ids.isNotEmpty()) {
            attachmentStore?.deleteForTransactions(ids)
            transactionDao.deleteByIds(ids)
        }
    }

    // ===== 记账附件（v2.9.17）=====

    fun observeAttachments(transactionId: Long): Flow<List<com.example.focusreminder.core.database.BookTransactionAttachmentEntity>> =
        database.bookTransactionAttachmentDao().observeByTransaction(transactionId)

    fun observeAttachmentCounts(): Flow<List<com.example.focusreminder.core.database.AttachmentCountRow>> =
        database.bookTransactionAttachmentDao().observeCounts()

    suspend fun insertAttachments(
        transactionId: Long,
        staged: List<BookkeepingAttachmentStore.StagedAttachment>
    ) {
        attachmentStore?.insertForTransaction(transactionId, staged)
    }

    suspend fun deleteAttachmentsByIds(ids: List<Long>) {
        attachmentStore?.deleteByIds(ids)
    }

    /** 仅 JSON 恢复后对账：文件缺失的附件行清掉。 */
    suspend fun pruneMissingAttachments(): Int = attachmentStore?.pruneMissingFiles() ?: 0

    /** 恢复后对账：清孤儿附件文件。 */
    suspend fun sweepOrphanAttachmentFiles(): Int =
        attachmentStore?.sweepOrphanFiles() ?: 0

    suspend fun updateTransactionsCategory(ids: List<Long>, categoryId: Long?) {
        if (ids.isNotEmpty()) {
            transactionDao.updateCategory(ids, categoryId, System.currentTimeMillis())
        }
    }

    suspend fun addAccount(name: String, type: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val now = System.currentTimeMillis()
        return runCatching {
            accountDao.insert(
                BookAccountEntity(
                    name = trimmed,
                    type = type,
                    sortOrder = 100,
                    createdAt = now,
                    updatedAt = now,
                    syncId = UUID.randomUUID().toString()
                )
            )
        }.isSuccess
    }

    suspend fun updateAccount(id: Long, name: String, type: String): Boolean {
        val existing = accountDao.findById(id) ?: return false
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            accountDao.update(
                existing.copy(name = trimmed, type = type, updatedAt = System.currentTimeMillis())
            )
        }.isSuccess
    }

    suspend fun setAccountArchived(id: Long, archived: Boolean) {
        accountDao.setArchived(id, archived, System.currentTimeMillis())
    }

    suspend fun addCategory(name: String, kind: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val now = System.currentTimeMillis()
        return runCatching {
            categoryDao.insert(
                BookCategoryEntity(
                    name = trimmed,
                    kind = kind,
                    sortOrder = 100,
                    builtIn = false,
                    createdAt = now,
                    updatedAt = now,
                    syncId = UUID.randomUUID().toString()
                )
            )
        }.isSuccess
    }

    suspend fun updateCategory(id: Long, name: String, kind: String): Boolean {
        val existing = categoryDao.findById(id) ?: return false
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            categoryDao.update(
                existing.copy(name = trimmed, kind = kind, updatedAt = System.currentTimeMillis())
            )
        }.isSuccess
    }

    suspend fun setCategoryArchived(id: Long, archived: Boolean) {
        categoryDao.setArchived(id, archived, System.currentTimeMillis())
    }

    suspend fun upsertBudget(scopeType: String, categoryId: Long?, monthlyLimitCents: Long) {
        if (monthlyLimitCents <= 0L) {
            budgetDao.deleteByScope(scopeType, categoryId)
            return
        }
        val existing = budgetDao.findByScope(scopeType, categoryId)
        val now = System.currentTimeMillis()
        budgetDao.upsert(
            BookBudgetEntity(
                id = existing?.id ?: 0L,
                scopeType = scopeType,
                categoryId = categoryId,
                monthlyLimitCents = monthlyLimitCents,
                enabled = true,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                syncId = existing?.syncId ?: UUID.randomUUID().toString()
            )
        )
    }

    suspend fun deleteBudget(scopeType: String, categoryId: Long?) {
        budgetDao.deleteByScope(scopeType, categoryId)
    }

    val recentImports: Flow<List<BookImportBatchEntity>> = importBatchDao.observeRecent(20)

    suspend fun previewImport(result: BillParseResult): ImportPreview {
        val keys = result.rows.map { it.dedupKey }.distinct()
        val existing = existingDedupKeys(keys)
        val seen = HashSet<String>(keys.size)
        val newRows = ArrayList<ParsedBillRow>(keys.size)
        val duplicates = ArrayList<ParsedBillRow>()

        result.rows.forEach { row ->
            if (row.dedupKey in existing || !seen.add(row.dedupKey)) {
                duplicates += row
            } else {
                newRows += row
            }
        }
        return ImportPreview(
            result = result,
            newRows = newRows,
            duplicateCount = duplicates.size,
            duplicateSamples = duplicates.take(20)
        )
    }

    suspend fun commitImport(preview: ImportPreview): ImportOutcome =
        database.withTransaction { commitImportLocked(preview) }

    private suspend fun commitImportLocked(preview: ImportPreview): ImportOutcome {
        val now = System.currentTimeMillis()
        val accounts = accountDao.loadAll().filter { !it.archived }
        val categories = categoryDao.loadAll().filter { !it.archived }
        val accountByType = accounts
            .groupBy { it.type }
            .mapValues { (_, list) -> list.minByOrNull { it.sortOrder } }

        val batchId = importBatchDao.insert(
            BookImportBatchEntity(
                fileName = preview.result.fileName,
                source = preview.result.source.name,
                fileType = preview.result.fileType.name,
                importedAt = now,
                totalRows = preview.result.rows.size,
                insertedCount = 0,
                duplicateCount = preview.duplicateCount,
                skippedCount = preview.result.skippedCount,
                invalidCount = preview.result.invalidCount,
                expenseCents = 0L,
                incomeCents = 0L
            )
        )

        val entities = preview.newRows.map { row ->
            val kind = if (row.type == "INCOME") "INCOME" else "EXPENSE"
            val category = row.categoryName?.let { name ->
                categories.firstOrNull { it.kind == kind && it.name == name }
            }
            BookTransactionEntity(
                type = row.type,
                amountCents = row.amountCents,
                occurredAt = row.occurredAt,
                accountId = accountByType[row.accountType]?.id,
                categoryId = category?.id,
                merchant = row.merchant,
                description = row.description,
                note = row.note,
                source = preview.result.source.name,
                externalId = row.externalId,
                merchantOrderNo = row.merchantOrderNo,
                dedupKey = row.dedupKey,
                importBatchId = batchId,
                matchStatus = "NONE",
                rawJson = row.rawJson,
                createdAt = now,
                updatedAt = now,
                syncId = UUID.randomUUID().toString()
            )
        }

        val insertedIds = if (entities.isEmpty()) {
            emptyList()
        } else {
            transactionDao.insertAllIgnore(entities)
        }
        val insertedPairs = entities.zip(insertedIds).filter { it.second > 0L }
        var expenseCents = 0L
        var incomeCents = 0L
        insertedPairs.forEach { (entity, _) ->
            when (entity.type) {
                "EXPENSE" -> expenseCents += entity.amountCents
                "INCOME" -> incomeCents += entity.amountCents
            }
        }

        // 退款在全部插入后匹配，这样同批次内先出现的原支出也能被找到。
        val rowsByDedup = preview.newRows.associateBy { it.dedupKey }
        insertedPairs.forEach { (entity, id) ->
            val row = rowsByDedup[entity.dedupKey] ?: return@forEach
            if (!row.isRefund) return@forEach
            val candidate = transactionDao.findExpenseByOrderNo(
                row.merchantOrderNo,
                row.externalId
            ) ?: transactionDao.findExpenseCandidate(
                merchant = row.merchant,
                amountCents = row.amountCents,
                fromAt = row.occurredAt - 90L * 86_400_000L,
                toAt = row.occurredAt
            )
            if (candidate != null && candidate.id != id) {
                transactionDao.update(
                    entity.copy(
                        id = id,
                        refundOfTransactionId = candidate.id,
                        matchStatus = "MATCHED"
                    )
                )
            } else {
                transactionDao.update(entity.copy(id = id, matchStatus = "PENDING"))
            }
        }

        val raceDuplicates = entities.size - insertedPairs.size
        val batch = BookImportBatchEntity(
            id = batchId,
            fileName = preview.result.fileName,
            source = preview.result.source.name,
            fileType = preview.result.fileType.name,
            importedAt = now,
            totalRows = preview.result.rows.size,
            insertedCount = insertedPairs.size,
            duplicateCount = preview.duplicateCount + raceDuplicates,
            skippedCount = preview.result.skippedCount,
            invalidCount = preview.result.invalidCount,
            expenseCents = expenseCents,
            incomeCents = incomeCents
        )
        importBatchDao.update(batch)

        return ImportOutcome(
            batchId = batchId,
            insertedCount = insertedPairs.size,
            duplicateCount = batch.duplicateCount,
            skippedCount = batch.skippedCount,
            invalidCount = batch.invalidCount,
            expenseCents = expenseCents,
            incomeCents = incomeCents
        )
    }

    suspend fun undoImport(batchId: Long): Boolean =
        database.withTransaction { undoImportLocked(batchId) }

    private suspend fun undoImportLocked(batchId: Long): Boolean {
        val batch = importBatchDao.findById(batchId) ?: return false
        if (batch.undone) return false
        transactionDao.clearRefundLinksToBatch(batchId)
        transactionDao.deleteByImportBatchId(batchId)
        importBatchDao.markUndone(batchId)
        return true
    }

    suspend fun addOcrTransaction(
        typeHint: String,
        amountCents: Long,
        occurredAt: Long,
        merchant: String,
        categoryName: String?,
        accountType: String,
        toAccountType: String?,
        serial: String?,
        rawText: String
    ): OcrSaveResult =
        database.withTransaction {
            addOcrTransactionLocked(
                typeHint, amountCents, occurredAt, merchant,
                categoryName, accountType, toAccountType, serial, rawText
            )
        }

    private suspend fun addOcrTransactionLocked(
        typeHint: String,
        amountCents: Long,
        occurredAt: Long,
        merchant: String,
        categoryName: String?,
        accountType: String,
        toAccountType: String?,
        serial: String?,
        rawText: String
    ): OcrSaveResult {
        if (amountCents <= 0L) return OcrSaveResult(false, false)
        val type = when (typeHint) {
            "REFUND" -> "INCOME"
            "TRANSFER" -> "TRANSFER"
            "INCOME" -> "INCOME"
            else -> "EXPENSE"
        }
        val dedupKey = if (!serial.isNullOrBlank()) {
            "OCR:$serial"
        } else {
            "OCR:" + sha256("$occurredAt|$amountCents|$merchant")
        }
        if (transactionDao.findExistingDedupKeys(listOf(dedupKey)).isNotEmpty()) {
            return OcrSaveResult(false, true)
        }

        val accounts = accountDao.loadAll().filter { !it.archived }
        val account = accounts.firstOrNull { it.type == accountType } ?: accounts.firstOrNull()
        val toAccount = toAccountType?.let { target ->
            accounts.firstOrNull { it.type == target }
        }
        val kind = if (type == "INCOME") "INCOME" else "EXPENSE"
        val categories = categoryDao.loadAll().filter { !it.archived }
        val category = if (type == "TRANSFER") {
            null
        } else {
            val wanted = if (typeHint == "REFUND") "退款" else categoryName
            wanted?.let { name ->
                categories.firstOrNull { it.kind == kind && it.name == name }
            }
        }

        val now = System.currentTimeMillis()
        val expenseCents = if (type == "EXPENSE") amountCents else 0L
        val incomeCents = if (type == "INCOME") amountCents else 0L
        val batchId = importBatchDao.insert(
            BookImportBatchEntity(
                fileName = "截图识别",
                source = "OCR",
                fileType = "OCR",
                importedAt = now,
                totalRows = 1,
                insertedCount = 1,
                duplicateCount = 0,
                skippedCount = 0,
                invalidCount = 0,
                expenseCents = expenseCents,
                incomeCents = incomeCents
            )
        )
        val entity = BookTransactionEntity(
            type = type,
            amountCents = amountCents,
            occurredAt = occurredAt,
            accountId = account?.id,
            toAccountId = toAccount?.id,
            categoryId = category?.id,
            merchant = merchant.trim().ifBlank { "校园卡消费" },
            description = if (typeHint == "REFUND") "截图退款" else null,
            note = "来自截图 OCR",
            source = "OCR",
            dedupKey = dedupKey,
            importBatchId = batchId,
            matchStatus = if (typeHint == "REFUND") "PENDING" else "NONE",
            mealTag = if (type == "EXPENSE") {
                BookTransactionEntity.mealTagFor(occurredAt)
            } else {
                null
            },
            rawJson = null,
            createdAt = now,
            updatedAt = now,
            syncId = UUID.randomUUID().toString()
        )
        val insertedId = transactionDao.insertAllIgnore(listOf(entity)).firstOrNull() ?: -1L
        if (insertedId <= 0L) {
            importBatchDao.markUndone(batchId)
            return OcrSaveResult(false, true)
        }
        return OcrSaveResult(true, false)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private suspend fun existingDedupKeys(keys: List<String>): Set<String> {
        if (keys.isEmpty()) return emptySet()
        val result = mutableSetOf<String>()
        keys.chunked(900).forEach { chunk ->
            result += transactionDao.findExistingDedupKeys(chunk)
        }
        return result
    }

    private fun account(name: String, type: String, sortOrder: Int, now: Long) =
        BookAccountEntity(
            name = name,
            type = type,
            sortOrder = sortOrder,
            createdAt = now,
            updatedAt = now,
            syncId = UUID.randomUUID().toString()
        )

    private fun category(name: String, kind: String, sortOrder: Int, now: Long) =
        BookCategoryEntity(
            name = name,
            kind = kind,
            sortOrder = sortOrder,
            builtIn = true,
            createdAt = now,
            updatedAt = now,
            syncId = UUID.randomUUID().toString()
        )
}
