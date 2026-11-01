package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookTransactionDao {
    @Query("SELECT * FROM book_transaction WHERE occurredAt >= :startAt AND occurredAt < :endAt ORDER BY occurredAt DESC, id DESC")
    fun observeBetween(startAt: Long, endAt: Long): Flow<List<BookTransactionEntity>>

    @Query("SELECT * FROM book_transaction WHERE occurredAt >= :startAt AND occurredAt < :endAt ORDER BY occurredAt DESC, id DESC")
    suspend fun loadBetween(startAt: Long, endAt: Long): List<BookTransactionEntity>

    @Insert
    suspend fun insert(transaction: BookTransactionEntity): Long

    @Update
    suspend fun update(transaction: BookTransactionEntity)

    @Delete
    suspend fun delete(transaction: BookTransactionEntity)

    @Query("SELECT * FROM book_transaction WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookTransactionEntity?

    @Query("DELETE FROM book_transaction WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE book_transaction SET categoryId = :categoryId, updatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun updateCategory(ids: List<Long>, categoryId: Long?, updatedAt: Long)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(transactions: List<BookTransactionEntity>): List<Long>

    @Query("SELECT dedupKey FROM book_transaction WHERE dedupKey IN (:keys)")
    suspend fun findExistingDedupKeys(keys: List<String>): List<String>

    @Query("DELETE FROM book_transaction WHERE importBatchId = :batchId")
    suspend fun deleteByImportBatchId(batchId: Long)

    @Query(
        """
        UPDATE book_transaction
        SET refundOfTransactionId = NULL, matchStatus = 'PENDING'
        WHERE refundOfTransactionId IN (
            SELECT id FROM book_transaction WHERE importBatchId = :batchId
        )
        """
    )
    suspend fun clearRefundLinksToBatch(batchId: Long)

    @Query(
        """
        SELECT * FROM book_transaction
        WHERE type = 'EXPENSE'
          AND (
            (:orderNo IS NOT NULL AND merchantOrderNo = :orderNo)
            OR (:externalId IS NOT NULL AND externalId = :externalId)
          )
        ORDER BY occurredAt DESC
        LIMIT 1
        """
    )
    suspend fun findExpenseByOrderNo(orderNo: String?, externalId: String?): BookTransactionEntity?

    @Query(
        """
        SELECT * FROM book_transaction
        WHERE type = 'EXPENSE'
          AND merchant = :merchant
          AND amountCents = :amountCents
          AND occurredAt BETWEEN :fromAt AND :toAt
        ORDER BY occurredAt DESC
        LIMIT 1
        """
    )
    suspend fun findExpenseCandidate(
        merchant: String,
        amountCents: Long,
        fromAt: Long,
        toAt: Long
    ): BookTransactionEntity?

    @Query("SELECT * FROM book_transaction ORDER BY id")
    suspend fun loadAllBackup(): List<BookTransactionEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<BookTransactionEntity>)

    @Query("DELETE FROM book_transaction")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM book_transaction")
    suspend fun count(): Int

    @Query(
        """
        SELECT * FROM book_transaction
        WHERE type = :type
          AND amountCents = :amountCents
          AND merchant = :merchant
          AND ABS(occurredAt - :occurredAt) <= :windowMillis
        ORDER BY ABS(occurredAt - :occurredAt) ASC
        LIMIT 1
        """
    )
    suspend fun findSimilarTransaction(
        type: String,
        amountCents: Long,
        merchant: String,
        occurredAt: Long,
        windowMillis: Long
    ): BookTransactionEntity?
}
