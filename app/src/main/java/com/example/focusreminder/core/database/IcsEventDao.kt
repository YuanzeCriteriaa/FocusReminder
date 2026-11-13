package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IcsEventDao {

    @Query("SELECT * FROM ics_event ORDER BY startAt")
    fun observeAll(): Flow<List<IcsEventEntity>>

    @Query("SELECT * FROM ics_event")
    suspend fun loadAll(): List<IcsEventEntity>

    @Query("SELECT COUNT(*) FROM ics_event")
    suspend fun count(): Int

    @Insert
    suspend fun insertAll(events: List<IcsEventEntity>)

    @Query("DELETE FROM ics_event")
    suspend fun deleteAll()
}
