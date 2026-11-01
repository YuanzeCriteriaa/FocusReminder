package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface CalendarCompletionLogDao {

    @Query("SELECT * FROM calendar_completion_log ORDER BY id")
    suspend fun loadAllBackup(): List<CalendarCompletionLogEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<CalendarCompletionLogEntity>)

    @Query("DELETE FROM calendar_completion_log")
    suspend fun deleteAll()
}
