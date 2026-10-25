package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusRuleDao {

    @Query("SELECT * FROM focus_rule ORDER BY id")
    fun observeAll(): Flow<List<FocusRuleEntity>>

    @Query("SELECT * FROM focus_rule WHERE enabled = 1")
    suspend fun loadEnabled(): List<FocusRuleEntity>

    @Upsert
    suspend fun upsert(rule: FocusRuleEntity)

    @Query("DELETE FROM focus_rule WHERE id = :id")
    suspend fun deleteById(id: Long)
}
