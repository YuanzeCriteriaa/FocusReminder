package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusRuleDao {

    @Query("SELECT * FROM focus_rule ORDER BY id")
    fun observeAll(): Flow<List<FocusRuleEntity>>

    @Query("SELECT * FROM focus_rule ORDER BY id")
    suspend fun loadAll(): List<FocusRuleEntity>

    @Query("SELECT * FROM focus_rule WHERE enabled = 1 ORDER BY id")
    suspend fun loadEnabled(): List<FocusRuleEntity>

    @Query("SELECT * FROM focus_rule WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): FocusRuleEntity?

    @Query("SELECT * FROM focus_rule WHERE packageName = :packageName LIMIT 1")
    suspend fun findByPackage(packageName: String): FocusRuleEntity?

    @Query("SELECT MAX(notificationId) FROM focus_rule")
    suspend fun maxNotificationId(): Int?

    @Upsert
    suspend fun upsert(rule: FocusRuleEntity)

    @Query("DELETE FROM focus_rule WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE focus_rule SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAt: Long)

    @Query("SELECT * FROM focus_rule ORDER BY id")
    suspend fun loadAllBackup(): List<FocusRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBackup(rows: List<FocusRuleEntity>)

    @Query("DELETE FROM focus_rule")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM focus_rule")
    suspend fun count(): Int
}
