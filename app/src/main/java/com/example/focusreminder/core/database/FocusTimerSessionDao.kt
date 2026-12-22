package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusTimerSessionDao {

    @Upsert
    suspend fun upsert(entity: FocusTimerSessionEntity): Long

    @Query("DELETE FROM focus_timer_session WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE focus_timer_session SET reflection = :reflection WHERE id = :id")
    suspend fun updateReflection(id: Long, reflection: String?)

    @Query("SELECT * FROM focus_timer_session WHERE status = 'COMPLETED' ORDER BY endedAt DESC LIMIT :limit")
    suspend fun loadRecentCompleted(limit: Int): List<FocusTimerSessionEntity>

    @Query("SELECT * FROM focus_timer_session ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<FocusTimerSessionEntity>>

    @Query(
        "SELECT * FROM focus_timer_session " +
            "WHERE startedAt >= :startMillis AND startedAt < :endMillis " +
            "ORDER BY startedAt DESC"
    )
    fun observeBetween(startMillis: Long, endMillis: Long): Flow<List<FocusTimerSessionEntity>>

    @Query(
        "SELECT * FROM focus_timer_session " +
            "WHERE startedAt >= :startMillis AND startedAt < :endMillis " +
            "ORDER BY startedAt DESC"
    )
    suspend fun loadBetween(startMillis: Long, endMillis: Long): List<FocusTimerSessionEntity>

    @Query("SELECT COUNT(*) FROM focus_timer_session")
    suspend fun count(): Int

    @Query("SELECT * FROM focus_timer_session ORDER BY id")
    suspend fun loadAllBackup(): List<FocusTimerSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(items: List<FocusTimerSessionEntity>)

    @Query("DELETE FROM focus_timer_session")
    suspend fun deleteAll()
}
