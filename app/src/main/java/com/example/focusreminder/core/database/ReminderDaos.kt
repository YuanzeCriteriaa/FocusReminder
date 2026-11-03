package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderItemDao {

    @Query("SELECT * FROM reminder_item ORDER BY startDate ASC, id ASC")
    fun observeAll(): Flow<List<ReminderItemEntity>>

    @Query("SELECT * FROM reminder_item ORDER BY startDate ASC, id ASC")
    suspend fun loadAll(): List<ReminderItemEntity>

    @Query("SELECT * FROM reminder_item WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): ReminderItemEntity?

    @Insert
    suspend fun insert(item: ReminderItemEntity): Long

    @Update
    suspend fun update(item: ReminderItemEntity)

    @Query("UPDATE reminder_item SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM reminder_item WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM reminder_item ORDER BY id")
    suspend fun loadAllBackup(): List<ReminderItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<ReminderItemEntity>)

    @Query("DELETE FROM reminder_item")
    suspend fun deleteAll()
}

@Dao
interface ReminderOccurrenceDao {

    @Query(
        """
        SELECT * FROM reminder_occurrence
        WHERE scheduledAt >= :start AND scheduledAt < :end
        ORDER BY scheduledAt ASC
        """
    )
    fun observeBetween(start: Long, end: Long): Flow<List<ReminderOccurrenceEntity>>

    @Query("SELECT * FROM reminder_occurrence WHERE status = 'PENDING' ORDER BY scheduledAt ASC")
    fun observePending(): Flow<List<ReminderOccurrenceEntity>>

    @Query("SELECT * FROM reminder_occurrence WHERE status = 'PENDING' ORDER BY scheduledAt ASC")
    suspend fun loadPending(): List<ReminderOccurrenceEntity>

    @Query(
        """
        SELECT * FROM reminder_occurrence
        WHERE reminderId = :reminderId AND status = 'PENDING'
        ORDER BY scheduledAt ASC LIMIT 1
        """
    )
    suspend fun findPending(reminderId: Long): ReminderOccurrenceEntity?

    @Query(
        """
        SELECT * FROM reminder_occurrence
        WHERE reminderId = :reminderId AND scheduledAt = :scheduledAt LIMIT 1
        """
    )
    suspend fun find(reminderId: Long, scheduledAt: Long): ReminderOccurrenceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(occurrence: ReminderOccurrenceEntity): Long

    @Update
    suspend fun update(occurrence: ReminderOccurrenceEntity)

    @Query(
        """
        UPDATE reminder_occurrence
        SET status = :status, completedAt = :completedAt, nextAlertAt = NULL, updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun setFinished(
        id: Long,
        status: String,
        completedAt: Long?,
        updatedAt: Long
    )

    @Query("UPDATE reminder_occurrence SET status = 'MISSED', nextAlertAt = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markMissed(id: Long, updatedAt: Long)

    @Query(
        """
        UPDATE reminder_occurrence SET status = 'MISSED', nextAlertAt = NULL, updatedAt = :updatedAt
        WHERE reminderId = :reminderId AND status = 'PENDING'
        """
    )
    suspend fun markAllPendingMissed(reminderId: Long, updatedAt: Long)

    @Query("DELETE FROM reminder_occurrence WHERE reminderId = :reminderId")
    suspend fun deleteForReminder(reminderId: Long)

    @Query(
        """
        DELETE FROM reminder_occurrence
        WHERE reminderId = :reminderId AND scheduledAt >= :fromScheduledAt
        """
    )
    suspend fun deleteFrom(reminderId: Long, fromScheduledAt: Long)

    @Query("DELETE FROM reminder_occurrence WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM reminder_occurrence ORDER BY id")
    suspend fun loadAllBackup(): List<ReminderOccurrenceEntity>

    @Query("SELECT * FROM reminder_occurrence ORDER BY scheduledAt DESC")
    suspend fun loadAll(): List<ReminderOccurrenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<ReminderOccurrenceEntity>)

    @Query("DELETE FROM reminder_occurrence")
    suspend fun deleteAll()
}
