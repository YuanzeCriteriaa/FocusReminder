package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface FocusStatsDao {

    @Insert
    suspend fun insertSegment(segment: FocusSegmentEntity): Long

    @Query("SELECT * FROM focus_segment WHERE startAt >= :startAt AND startAt < :endAt ORDER BY startAt DESC")
    suspend fun segmentsBetween(startAt: Long, endAt: Long): List<FocusSegmentEntity>

    @Query("SELECT * FROM focus_segment WHERE startAt < :cutoff ORDER BY startAt")
    suspend fun segmentsBefore(cutoff: Long): List<FocusSegmentEntity>

    @Query("DELETE FROM focus_segment WHERE startAt < :cutoff")
    suspend fun deleteSegmentsBefore(cutoff: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDaily(rows: List<FocusDailyUsageEntity>)

    @Query("SELECT * FROM focus_daily_usage WHERE date >= :startDate AND date <= :endDate ORDER BY date")
    suspend fun dailyBetween(startDate: String, endDate: String): List<FocusDailyUsageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonthly(rows: List<FocusMonthlyAggEntity>)

    @Query("DELETE FROM focus_daily_usage WHERE date < :cutoffDate")
    suspend fun deleteDailyBefore(cutoffDate: String)
}
