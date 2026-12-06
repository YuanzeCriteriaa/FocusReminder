package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** 附件计数投影（列表角标用）。 */
data class AttachmentCountRow(
    val transactionId: Long,
    val cnt: Int
)

@Dao
interface BookTransactionAttachmentDao {
    @Query(
        "SELECT * FROM book_transaction_attachment WHERE transactionId = :transactionId " +
            "ORDER BY displayOrder, id"
    )
    fun observeByTransaction(transactionId: Long): Flow<List<BookTransactionAttachmentEntity>>

    @Query(
        "SELECT * FROM book_transaction_attachment WHERE transactionId = :transactionId " +
            "ORDER BY displayOrder, id"
    )
    suspend fun listByTransaction(transactionId: Long): List<BookTransactionAttachmentEntity>

    @Query("SELECT * FROM book_transaction_attachment WHERE transactionId IN (:transactionIds)")
    suspend fun listByTransactions(transactionIds: List<Long>): List<BookTransactionAttachmentEntity>

    @Query("SELECT * FROM book_transaction_attachment WHERE id IN (:ids)")
    suspend fun listByIds(ids: List<Long>): List<BookTransactionAttachmentEntity>

    @Insert
    suspend fun insertAll(rows: List<BookTransactionAttachmentEntity>)

    @Query("DELETE FROM book_transaction_attachment WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM book_transaction_attachment WHERE transactionId IN (:transactionIds)")
    suspend fun deleteForTransactions(transactionIds: List<Long>)

    @Query("SELECT * FROM book_transaction_attachment")
    suspend fun listAll(): List<BookTransactionAttachmentEntity>

    @Query(
        "SELECT transactionId, COUNT(*) AS cnt FROM book_transaction_attachment " +
            "GROUP BY transactionId"
    )
    fun observeCounts(): Flow<List<AttachmentCountRow>>

    @Query("SELECT * FROM book_transaction_attachment ORDER BY id")
    suspend fun loadAllBackup(): List<BookTransactionAttachmentEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<BookTransactionAttachmentEntity>)

    @Query("DELETE FROM book_transaction_attachment")
    suspend fun deleteAll()
}
