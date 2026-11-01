package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarCategoryDao {

    @Query("SELECT * FROM calendar_category ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<CalendarCategoryEntity>>

    @Query("SELECT COUNT(*) FROM calendar_category")
    suspend fun count(): Int

    @Insert
    suspend fun insert(category: CalendarCategoryEntity): Long

    @Query("SELECT * FROM calendar_category ORDER BY id")
    suspend fun loadAllBackup(): List<CalendarCategoryEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<CalendarCategoryEntity>)

    @Query("DELETE FROM calendar_category")
    suspend fun deleteAll()
}
