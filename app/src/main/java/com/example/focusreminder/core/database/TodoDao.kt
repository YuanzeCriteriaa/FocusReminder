package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    @Upsert
    suspend fun upsert(todo: TodoEntity): Long

    @Query("SELECT * FROM todo WHERE id = :id")
    suspend fun findById(id: Long): TodoEntity?

    @Query("SELECT * FROM todo WHERE completedAt IS NULL AND enabled = 1 ORDER BY startAt")
    fun observeActive(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todo WHERE completedAt IS NULL AND enabled = 1")
    suspend fun loadActive(): List<TodoEntity>

    @Query("SELECT * FROM todo ORDER BY startAt")
    suspend fun loadAll(): List<TodoEntity>

    @Query("UPDATE todo SET completedAt = :completedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?)

    @Query("UPDATE todo SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM todo WHERE id = :id")
    suspend fun delete(id: Long)
}
