package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookAccountDao {
    @Query("SELECT * FROM book_account WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<BookAccountEntity>>

    @Query("SELECT * FROM book_account ORDER BY archived, sortOrder, id")
    fun observeAllIncludingArchived(): Flow<List<BookAccountEntity>>

    @Query("SELECT * FROM book_account WHERE archived = 0 ORDER BY sortOrder, id")
    suspend fun loadAll(): List<BookAccountEntity>

    @Query("SELECT COUNT(*) FROM book_account")
    suspend fun count(): Int

    @Query("SELECT * FROM book_account WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): BookAccountEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<BookAccountEntity>)

    @Insert
    suspend fun insert(account: BookAccountEntity): Long

    @Update
    suspend fun update(account: BookAccountEntity)

    @Query("UPDATE book_account SET archived = :archived, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, updatedAt: Long)

    @Query("SELECT * FROM book_account ORDER BY id")
    suspend fun loadAllBackup(): List<BookAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<BookAccountEntity>)

    @Query("DELETE FROM book_account")
    suspend fun deleteAll()
}
