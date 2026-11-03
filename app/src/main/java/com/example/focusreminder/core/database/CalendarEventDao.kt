package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarEventDao {

    @Query(
        """
        SELECT * FROM calendar_event
        WHERE enabled = 1 AND startAt < :end AND endAt > :start
        ORDER BY startAt ASC
        """
    )
    fun observeBetween(start: Long, end: Long): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_event WHERE id = :id")
    suspend fun findById(id: Long): CalendarEventEntity?

    @Query(
        """
        SELECT * FROM calendar_event
        WHERE enabled = 1 AND endAt > :now
        ORDER BY startAt ASC
        """
    )
    suspend fun upcoming(now: Long): List<CalendarEventEntity>

    @Insert
    suspend fun insert(event: CalendarEventEntity): Long

    @Update
    suspend fun update(event: CalendarEventEntity)

    @Query("DELETE FROM calendar_event WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM calendar_event ORDER BY id")
    suspend fun loadAllBackup(): List<CalendarEventEntity>

    @Query("SELECT * FROM calendar_event ORDER BY startAt DESC")
    suspend fun loadAll(): List<CalendarEventEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<CalendarEventEntity>)

    @Query("DELETE FROM calendar_event")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM calendar_event")
    suspend fun count(): Int
}
