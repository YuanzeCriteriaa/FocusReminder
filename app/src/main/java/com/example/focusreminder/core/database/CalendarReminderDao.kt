package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface CalendarReminderDao {

    @Query("SELECT * FROM calendar_reminder WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun findForItem(itemType: String, itemId: Long): List<CalendarReminderEntity>

    @Query("SELECT * FROM calendar_reminder WHERE id = :id")
    suspend fun findById(id: Long): CalendarReminderEntity?

    @Query(
        """
        SELECT * FROM calendar_reminder
        WHERE enabled = 1 AND absoluteAt IS NOT NULL AND absoluteAt > :now
        ORDER BY absoluteAt ASC
        """
    )
    suspend fun future(now: Long): List<CalendarReminderEntity>

    @Insert
    suspend fun insert(reminder: CalendarReminderEntity): Long

    @Query("DELETE FROM calendar_reminder WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun deleteForItem(itemType: String, itemId: Long)

    @Query("DELETE FROM calendar_reminder WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM calendar_reminder ORDER BY id")
    suspend fun loadAllBackup(): List<CalendarReminderEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<CalendarReminderEntity>)

    @Query("DELETE FROM calendar_reminder")
    suspend fun deleteAll()
}
