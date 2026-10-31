package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookImportBatchDao {

    @Query("SELECT * FROM book_import_batch ORDER BY importedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BookImportBatchEntity>>

    @Query("SELECT * FROM book_import_batch WHERE id = :id")
    suspend fun findById(id: Long): BookImportBatchEntity?

    @Insert
    suspend fun insert(batch: BookImportBatchEntity): Long

    @Update
    suspend fun update(batch: BookImportBatchEntity)

    @Query("UPDATE book_import_batch SET undone = 1 WHERE id = :id")
    suspend fun markUndone(id: Long)
}
