package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookBudgetDao {
    @Query("SELECT * FROM book_budget WHERE enabled = 1 ORDER BY scopeType, categoryId")
    fun observeAll(): Flow<List<BookBudgetEntity>>

    @Query("SELECT * FROM book_budget WHERE enabled = 1")
    suspend fun loadAll(): List<BookBudgetEntity>

    @Query("SELECT * FROM book_budget WHERE scopeType = :scopeType AND (categoryId = :categoryId OR (:categoryId IS NULL AND categoryId IS NULL)) LIMIT 1")
    suspend fun findByScope(scopeType: String, categoryId: Long?): BookBudgetEntity?

    @Upsert
    suspend fun upsert(budget: BookBudgetEntity)

    @Query("DELETE FROM book_budget WHERE scopeType = :scopeType AND (categoryId = :categoryId OR (:categoryId IS NULL AND categoryId IS NULL))")
    suspend fun deleteByScope(scopeType: String, categoryId: Long?)

    @Query("SELECT * FROM book_budget ORDER BY id")
    suspend fun loadAllBackup(): List<BookBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<BookBudgetEntity>)

    @Query("DELETE FROM book_budget")
    suspend fun deleteAll()
}
