package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookCategoryDao {
    @Query("SELECT * FROM book_category WHERE archived = 0 ORDER BY kind, sortOrder, id")
    fun observeAll(): Flow<List<BookCategoryEntity>>

    @Query("SELECT * FROM book_category ORDER BY archived, kind, sortOrder, id")
    fun observeAllIncludingArchived(): Flow<List<BookCategoryEntity>>

    @Query("SELECT * FROM book_category WHERE archived = 0 ORDER BY kind, sortOrder, id")
    suspend fun loadAll(): List<BookCategoryEntity>

    @Query("SELECT COUNT(*) FROM book_category")
    suspend fun count(): Int

    @Query("SELECT * FROM book_category WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<BookCategoryEntity>)

    @Insert
    suspend fun insert(category: BookCategoryEntity): Long

    @Update
    suspend fun update(category: BookCategoryEntity)

    @Query("UPDATE book_category SET archived = :archived, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, updatedAt: Long)

    @Query("SELECT * FROM book_category ORDER BY id")
    suspend fun loadAllBackup(): List<BookCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<BookCategoryEntity>)

    @Query("DELETE FROM book_category")
    suspend fun deleteAll()
}
