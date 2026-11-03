package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarTaskDao {

    @Query(
        """
        SELECT * FROM calendar_task
        WHERE enabled = 1 AND dueAt IS NOT NULL AND dueAt >= :start AND dueAt < :end
        ORDER BY completedAt IS NOT NULL ASC, dueAt ASC
        """
    )
    fun observeBetween(start: Long, end: Long): Flow<List<CalendarTaskEntity>>

    @Query("SELECT * FROM calendar_task WHERE id = :id")
    suspend fun findById(id: Long): CalendarTaskEntity?

    @Query(
        """
        SELECT * FROM calendar_task
        WHERE enabled = 1 AND completedAt IS NULL AND dueAt IS NOT NULL AND dueAt > :now
        ORDER BY dueAt ASC
        """
    )
    suspend fun upcoming(now: Long): List<CalendarTaskEntity>

    @Insert
    suspend fun insert(task: CalendarTaskEntity): Long

    @Update
    suspend fun update(task: CalendarTaskEntity)

    @Query("UPDATE calendar_task SET completedAt = :completedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM calendar_task WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM calendar_task ORDER BY id")
    suspend fun loadAllBackup(): List<CalendarTaskEntity>

    @Query("SELECT * FROM calendar_task ORDER BY dueAt DESC")
    suspend fun loadAll(): List<CalendarTaskEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<CalendarTaskEntity>)

    @Query("DELETE FROM calendar_task")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM calendar_task")
    suspend fun count(): Int
}
