package com.example.focusreminder.bookkeeping.data

import com.example.focusreminder.core.database.BookAccountDao
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookBudgetDao
import com.example.focusreminder.core.database.BookBudgetEntity
import com.example.focusreminder.core.database.BookCategoryDao
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionDao
import com.example.focusreminder.core.database.BookTransactionEntity
import android.util.Log
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class BookkeepingRepository(
    private val accountDao: BookAccountDao,
    private val categoryDao: BookCategoryDao,
    private val transactionDao: BookTransactionDao,
    private val budgetDao: BookBudgetDao
) {
    val accounts: Flow<List<BookAccountEntity>> = accountDao.observeAll()
    val categories: Flow<List<BookCategoryEntity>> = categoryDao.observeAll()
    val budgets: Flow<List<BookBudgetEntity>> = budgetDao.observeAll()

    fun observeTransactions(startAt: Long, endAt: Long): Flow<List<BookTransactionEntity>> =
        transactionDao.observeBetween(startAt, endAt)

    suspend fun loadTransactions(startAt: Long, endAt: Long): List<BookTransactionEntity> =
        transactionDao.loadBetween(startAt, endAt)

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
        note: String? = null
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
                createdAt = now,
                updatedAt = now,
                syncId = UUID.randomUUID().toString()
            )
        )
    }

    suspend fun deleteTransaction(id: Long) {
        val transaction = transactionDao.findById(id) ?: return
        transactionDao.delete(transaction)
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
