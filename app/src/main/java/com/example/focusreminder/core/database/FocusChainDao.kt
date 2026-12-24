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

    @Query("SELECT * FROM focus_chain WHERE status = 'ACTIVE' ORDER BY updatedAt DESC, id DESC LIMIT 1")
    fun observeActiveChain(): Flow<FocusChainEntity?>

    @Query("SELECT * FROM focus_chain WHERE status = 'ACTIVE' ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun loadActiveChain(): FocusChainEntity?

    @Query("SELECT * FROM focus_chain WHERE status != 'ACTIVE' ORDER BY COALESCE(archivedAt, updatedAt) DESC, id DESC")
    fun observeArchivedChains(): Flow<List<FocusChainEntity>>

    @Query("UPDATE focus_chain SET selectedNodeId = :nodeId, updatedAt = :updatedAt WHERE id = :chainId")
    suspend fun updateSelectedNode(chainId: Long, nodeId: Long?, updatedAt: Long)

    @Query("DELETE FROM focus_chain WHERE id = :id")
    suspend fun deleteChainById(id: Long)

    @Query("DELETE FROM focus_chain")
    suspend fun deleteAllChains()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllChainsBackup(items: List<FocusChainEntity>)

    // ===== 导图节点（v2.18.0）=====

    @Upsert
    suspend fun upsertNode(node: FocusChainNodeEntity): Long

    @Query("SELECT * FROM focus_chain_node WHERE chainId = :chainId ORDER BY sortOrder ASC, id ASC")
    fun observeNodesByChain(chainId: Long): Flow<List<FocusChainNodeEntity>>

    @Query("SELECT * FROM focus_chain_node WHERE chainId = :chainId ORDER BY sortOrder ASC, id ASC")
    suspend fun loadNodesByChain(chainId: Long): List<FocusChainNodeEntity>

    @Query("SELECT * FROM focus_chain_node WHERE id = :id LIMIT 1")
    suspend fun findNodeById(id: Long): FocusChainNodeEntity?

    @Query("DELETE FROM focus_chain_node WHERE id IN (:ids)")
    suspend fun deleteNodesByIds(ids: List<Long>)

    @Query("DELETE FROM focus_chain_node WHERE chainId = :chainId")
    suspend fun deleteNodesByChain(chainId: Long)

    @Query("SELECT * FROM focus_chain_node ORDER BY id ASC")
    suspend fun loadAllNodesBackup(): List<FocusChainNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllNodesBackup(items: List<FocusChainNodeEntity>)

    @Query("DELETE FROM focus_chain_node")
    suspend fun deleteAllNodes()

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
