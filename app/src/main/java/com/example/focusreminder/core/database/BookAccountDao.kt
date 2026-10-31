package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookAccountDao {
    @Query("SELECT * FROM book_account WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<BookAccountEntity>>

    @Query("SELECT * FROM book_account WHERE archived = 0 ORDER BY sortOrder, id")
    suspend fun loadAll(): List<BookAccountEntity>

    @Query("SELECT COUNT(*) FROM book_account")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<BookAccountEntity>)
}
