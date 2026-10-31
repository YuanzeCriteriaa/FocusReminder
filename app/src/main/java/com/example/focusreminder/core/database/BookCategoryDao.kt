package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookCategoryDao {
    @Query("SELECT * FROM book_category WHERE archived = 0 ORDER BY kind, sortOrder, id")
    fun observeAll(): Flow<List<BookCategoryEntity>>

    @Query("SELECT * FROM book_category WHERE archived = 0 ORDER BY kind, sortOrder, id")
    suspend fun loadAll(): List<BookCategoryEntity>

    @Query("SELECT COUNT(*) FROM book_category")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<BookCategoryEntity>)
}
