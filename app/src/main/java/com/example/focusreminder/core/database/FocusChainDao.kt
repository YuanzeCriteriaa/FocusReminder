package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusChainDao {

    @Upsert
    suspend fun upsertChain(chain: FocusChainEntity): Long

    @Query("SELECT * FROM focus_chain ORDER BY id ASC")
    fun observeChains(): Flow<List<FocusChainEntity>>

    @Query("SELECT * FROM focus_chain ORDER BY id ASC")
    suspend fun loadAllChains(): List<FocusChainEntity>

    @Query("SELECT * FROM focus_chain WHERE id = :id LIMIT 1")
    suspend fun findChainById(id: Long): FocusChainEntity?

    @Query("DELETE FROM focus_chain")
    suspend fun deleteAllChains()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllChainsBackup(items: List<FocusChainEntity>)

    // ===== 判例库 =====

    @Upsert
    suspend fun upsertPrecedent(precedent: FocusChainPrecedentEntity): Long

    @Query("SELECT * FROM focus_chain_precedent WHERE chainId = :chainId ORDER BY useCount DESC, updatedAt DESC")
    fun observePrecedents(chainId: Long): Flow<List<FocusChainPrecedentEntity>>

    @Query("SELECT * FROM focus_chain_precedent WHERE id = :id LIMIT 1")
    suspend fun findPrecedentById(id: Long): FocusChainPrecedentEntity?

    @Query("DELETE FROM focus_chain_precedent WHERE id = :id")
    suspend fun deletePrecedent(id: Long)

    @Query("SELECT * FROM focus_chain_precedent ORDER BY id ASC")
    suspend fun loadAllPrecedentsBackup(): List<FocusChainPrecedentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllPrecedentsBackup(items: List<FocusChainPrecedentEntity>)

    @Query("DELETE FROM focus_chain_precedent")
    suspend fun deleteAllPrecedents()

    // ===== 每日打卡项 =====

    @Upsert
    suspend fun upsertCheckinGoal(goal: FocusCheckinGoalEntity): Long

    @Query("SELECT * FROM focus_checkin_goal ORDER BY sortOrder ASC, id ASC")
    fun observeCheckinGoals(): Flow<List<FocusCheckinGoalEntity>>

    @Query("SELECT * FROM focus_checkin_goal ORDER BY sortOrder ASC, id ASC")
    suspend fun loadAllCheckinGoals(): List<FocusCheckinGoalEntity>

    @Query("DELETE FROM focus_checkin_goal WHERE id = :id")
    suspend fun deleteCheckinGoal(id: Long)

    @Query("SELECT * FROM focus_checkin_goal ORDER BY id ASC")
    suspend fun loadAllCheckinGoalsBackup(): List<FocusCheckinGoalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCheckinGoalsBackup(items: List<FocusCheckinGoalEntity>)

    @Query("DELETE FROM focus_checkin_goal")
    suspend fun deleteAllCheckinGoals()
}
