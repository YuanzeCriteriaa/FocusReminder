package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    @Upsert
    suspend fun upsert(todo: TodoEntity): Long

    @Query("SELECT * FROM todo WHERE id = :id")
    suspend fun findById(id: Long): TodoEntity?

    @Query("SELECT * FROM todo WHERE externalKey = :externalKey LIMIT 1")
    suspend fun findByExternalKey(externalKey: String): TodoEntity?

    @Query("SELECT * FROM todo WHERE completedAt IS NULL AND enabled = 1 ORDER BY startAt")
    fun observeActive(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todo WHERE completedAt IS NULL AND enabled = 0 ORDER BY startAt")
    fun observeDisabled(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todo WHERE completedAt IS NOT NULL ORDER BY completedAt DESC")
    fun observeCompleted(): Flow<List<TodoEntity>>

    @Query("DELETE FROM todo WHERE completedAt IS NOT NULL")
    suspend fun clearCompleted()

    @Query("SELECT * FROM todo WHERE completedAt IS NULL AND enabled = 1")
    suspend fun loadActive(): List<TodoEntity>

    @Query("SELECT * FROM todo ORDER BY startAt")
    suspend fun loadAll(): List<TodoEntity>

    @Query("SELECT * FROM todo ORDER BY id")
    suspend fun loadAllBackup(): List<TodoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(items: List<TodoEntity>)

    @Query("DELETE FROM todo")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM todo WHERE completedAt IS NULL")
    suspend fun countActive(): Int

    @Query("UPDATE todo SET completedAt = :completedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?)

    @Query("UPDATE todo SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM todo WHERE id = :id")
    suspend fun delete(id: Long)
}
