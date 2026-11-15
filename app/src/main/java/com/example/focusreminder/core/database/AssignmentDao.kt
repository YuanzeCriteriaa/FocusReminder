package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AssignmentDao {

    @Upsert
    suspend fun upsert(assignment: AssignmentEntity): Long

    @Query("SELECT * FROM assignment WHERE id = :id")
    suspend fun findById(id: Long): AssignmentEntity?

    @Query("SELECT * FROM assignment WHERE externalKey = :externalKey LIMIT 1")
    suspend fun findByExternalKey(externalKey: String): AssignmentEntity?

    @Query("SELECT * FROM assignment WHERE completedAt IS NULL ORDER BY dueAt")
    fun observeUnfinished(): Flow<List<AssignmentEntity>>

    @Query("SELECT * FROM assignment ORDER BY completedAt IS NOT NULL, dueAt")
    fun observeAll(): Flow<List<AssignmentEntity>>

    @Query("SELECT * FROM assignment ORDER BY dueAt")
    suspend fun loadAll(): List<AssignmentEntity>

    @Query("UPDATE assignment SET completedAt = :completedAt, updatedAt = :now WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?, now: Long)

    @Query("DELETE FROM assignment WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM assignment WHERE completedAt IS NULL")
    suspend fun countUnfinished(): Int

    @Query("SELECT * FROM assignment ORDER BY id")
    suspend fun loadAllBackup(): List<AssignmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(items: List<AssignmentEntity>)

    @Query("DELETE FROM assignment")
    suspend fun deleteAll()
}
