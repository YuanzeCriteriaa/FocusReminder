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
}
