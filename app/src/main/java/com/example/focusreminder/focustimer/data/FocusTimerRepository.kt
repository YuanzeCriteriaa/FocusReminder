package com.example.focusreminder.focustimer.data

import androidx.room.withTransaction
import com.example.focusreminder.core.database.FocusBookDatabase
import com.example.focusreminder.core.database.FocusChainDao
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainNodeEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionDao
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FocusTimerRepository(
    private val sessionDao: FocusTimerSessionDao,
    private val chainDao: FocusChainDao,
    private val database: FocusBookDatabase
) {
    private val seedMutex = Mutex()

    // ===== 会话记录 =====

    fun observeAllSessions(): Flow<List<FocusTimerSessionEntity>> = sessionDao.observeAll()

    suspend fun loadSessionsBetween(startMillis: Long, endMillis: Long): List<FocusTimerSessionEntity> =
        sessionDao.loadBetween(startMillis, endMillis)

    suspend fun insertSession(entity: FocusTimerSessionEntity): Long = sessionDao.upsert(entity)

    suspend fun deleteSession(id: Long) = sessionDao.delete(id)

    suspend fun updateSessionReflection(sessionId: Long, reflection: String?) {
        val clean = reflection?.trim()?.takeIf { it.isNotEmpty() }
        sessionDao.updateReflection(sessionId, clean)
    }

    suspend fun loadRecentCompleted(limit: Int = 5): List<FocusTimerSessionEntity> =
        sessionDao.loadRecentCompleted(limit)

    suspend fun countSessions(): Int = sessionDao.count()

    // ===== 专注链（v2.18.0 单活跃链 + 归档）=====

    fun observeChains(): Flow<List<FocusChainEntity>> = chainDao.observeChains()

    fun observeActiveChain(): Flow<FocusChainEntity?> = chainDao.observeActiveChain()

    fun observeArchivedChains(): Flow<List<FocusChainEntity>> = chainDao.observeArchivedChains()

    suspend fun loadActiveChain(): FocusChainEntity? = chainDao.loadActiveChain()

    suspend fun findChain(id: Long): FocusChainEntity? = chainDao.findChainById(id)

    suspend fun loadAllChains(): List<FocusChainEntity> = chainDao.loadAllChains()

    suspend fun saveChain(chain: FocusChainEntity): Long =
        chainDao.upsertChain(chain.copy(updatedAt = System.currentTimeMillis()))

    /**
     * 新建专注链并自动创建同名根节点（parentId = null），同时选中该根节点。
     * 若当前已有活跃链，先返回 null 由上层提示（单活跃链约束）。
     */
    suspend fun createChainWithRoot(
        name: String,
        cue: String?,
        defaultMode: String,
        defaultDurationMinutes: Int,
        checkinGoalIdsJson: String?,
        strictDisciplineEnabled: Boolean
    ): Pair<FocusChainEntity, FocusChainNodeEntity>? = database.withTransaction {
        if (chainDao.loadActiveChain() != null) return@withTransaction null
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifBlank { "未命名专注链" }
        val chain = FocusChainEntity(
            name = cleanName,
            tier = FocusChainEntity.TIER_NORMAL,
            cue = cue?.trim()?.takeIf { it.isNotEmpty() },
            defaultMode = defaultMode,
            defaultDurationMinutes = defaultDurationMinutes.coerceIn(1, 240),
            checkinGoalIdsJson = checkinGoalIdsJson,
            createdAt = now,
            updatedAt = now,
            status = FocusChainEntity.STATUS_ACTIVE,
            archivedAt = null,
            selectedNodeId = null,
            strictDisciplineEnabled = strictDisciplineEnabled
        )
        val chainId = chainDao.upsertChain(chain)
        val root = FocusChainNodeEntity(
            chainId = chainId,
            parentId = null,
            title = cleanName,
            sortOrder = 0,
            completedAt = null,
            checklistJson = null,
            createdAt = now,
            updatedAt = now
        )
        val rootId = chainDao.upsertNode(root)
        val savedChain = chain.copy(id = chainId, selectedNodeId = rootId)
        chainDao.upsertChain(savedChain)
        savedChain to root.copy(id = rootId)
    }

    /** 结链（COMPLETED 或 ABANDONED），历史记录与节点保留供归档只读查看。 */
    suspend fun archiveChain(chainId: Long, completed: Boolean): Boolean {
        val existing = chainDao.findChainById(chainId) ?: return false
        val now = System.currentTimeMillis()
        val nextStatus = if (completed) {
            FocusChainEntity.STATUS_COMPLETED
        } else {
            FocusChainEntity.STATUS_ABANDONED
        }
        chainDao.upsertChain(
            existing.copy(
                status = nextStatus,
                archivedAt = now,
                updatedAt = now
            )
        )
        return true
    }

    /** 删除已归档专注链及其全部节点（不删除历史 focus_timer_session）。 */
    suspend fun deleteArchivedChain(chainId: Long) = database.withTransaction {
        val existing = chainDao.findChainById(chainId) ?: return@withTransaction
        if (existing.isActive) return@withTransaction
        chainDao.deleteNodesByChain(chainId)
        chainDao.deleteChainById(chainId)
    }

    suspend fun updateSelectedNode(chainId: Long, nodeId: Long?) {
        chainDao.updateSelectedNode(chainId, nodeId, System.currentTimeMillis())
    }

    // ===== 导图节点（v2.18.0）=====

    fun observeNodesByChain(chainId: Long): Flow<List<FocusChainNodeEntity>> =
        chainDao.observeNodesByChain(chainId)

    suspend fun loadNodesByChain(chainId: Long): List<FocusChainNodeEntity> =
        chainDao.loadNodesByChain(chainId)

    suspend fun findNode(id: Long): FocusChainNodeEntity? = chainDao.findNodeById(id)

    suspend fun upsertNode(node: FocusChainNodeEntity): Long {
        val now = System.currentTimeMillis()
        return chainDao.upsertNode(
            node.copy(
                title = node.title.trim().ifBlank { "未命名节点" },
                createdAt = if (node.createdAt == 0L) now else node.createdAt,
                updatedAt = now
            )
        )
    }

    suspend fun deleteNodeSubtree(chainId: Long, nodeId: Long): List<Long> = database.withTransaction {
        val nodes = chainDao.loadNodesByChain(chainId)
        val ids = FocusChainTreeLogic.collectSubtreeIds(nodes, nodeId)
        if (ids.isNotEmpty()) {
            chainDao.deleteNodesByIds(ids)
        }
        ids
    }

    // ===== 判例库 =====

    fun observePrecedents(chainId: Long): Flow<List<FocusChainPrecedentEntity>> =
        chainDao.observePrecedents(chainId)

    suspend fun recordPrecedent(
        chainId: Long,
        scope: String,
        existingId: Long?,
        newReason: String?
    ): String {
        val now = System.currentTimeMillis()
        if (existingId != null) {
            val found = chainDao.findPrecedentById(existingId)
            if (found != null) {
                chainDao.upsertPrecedent(found.copy(useCount = found.useCount + 1, updatedAt = now))
                return found.reason
            }
        }
        val clean = newReason?.trim()?.ifBlank { "未填写原因" } ?: "未填写原因"
        chainDao.upsertPrecedent(
            FocusChainPrecedentEntity(
                chainId = chainId,
                scope = scope,
                reason = clean,
                useCount = 1,
                createdAt = now,
                updatedAt = now
            )
        )
        return clean
    }

    suspend fun updatePrecedentReason(id: Long, reason: String) {
        val clean = reason.trim()
        if (clean.isEmpty()) return
        val existing = chainDao.findPrecedentById(id) ?: return
        chainDao.upsertPrecedent(existing.copy(reason = clean, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePrecedent(id: Long) = chainDao.deletePrecedent(id)

    // ===== 每日打卡项 =====

    fun observeCheckinGoals(): Flow<List<FocusCheckinGoalEntity>> = chainDao.observeCheckinGoals()

    suspend fun loadAllCheckinGoals(): List<FocusCheckinGoalEntity> = chainDao.loadAllCheckinGoals()

    suspend fun findCheckinGoal(id: Long): FocusCheckinGoalEntity? =
        chainDao.loadAllCheckinGoals().firstOrNull { it.id == id }

    suspend fun ensureDefaultCheckinGoal(): List<FocusCheckinGoalEntity> = seedMutex.withLock {
        val existing = chainDao.loadAllCheckinGoals()
        if (existing.isNotEmpty()) return@withLock existing
        val now = System.currentTimeMillis()
        val created = FocusCheckinGoalEntity(
            name = "学习",
            dailyTargetMinutes = 15,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now
        )
        val id = chainDao.upsertCheckinGoal(created)
        listOf(created.copy(id = id))
    }

    suspend fun saveCheckinGoal(goal: FocusCheckinGoalEntity): Long {
        val now = System.currentTimeMillis()
        return chainDao.upsertCheckinGoal(
            goal.copy(
                name = goal.name.trim().ifBlank { "打卡项" },
                dailyTargetMinutes = goal.dailyTargetMinutes.coerceIn(1, 720),
                createdAt = if (goal.createdAt == 0L) now else goal.createdAt,
                updatedAt = now
            )
        )
    }

    suspend fun deleteCheckinGoal(id: Long) = chainDao.deleteCheckinGoal(id)

    /** v2.18.0：仅预置默认每日打卡项；专注链保持空状态，由用户主动新建。 */
    suspend fun ensureSeeded() {
        ensureDefaultCheckinGoal()
    }
}
