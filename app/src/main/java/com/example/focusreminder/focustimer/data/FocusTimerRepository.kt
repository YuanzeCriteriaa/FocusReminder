package com.example.focusreminder.focustimer.data

import com.example.focusreminder.core.database.FocusChainDao
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionDao
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FocusTimerRepository(
    private val sessionDao: FocusTimerSessionDao,
    private val chainDao: FocusChainDao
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

    // ===== 专注链 =====

    fun observeChains(): Flow<List<FocusChainEntity>> = chainDao.observeChains()

    suspend fun ensureDefaultChain(): FocusChainEntity = seedMutex.withLock {
        val existing = chainDao.loadAllChains().firstOrNull()
        if (existing != null) return@withLock existing
        val now = System.currentTimeMillis()
        val created = FocusChainEntity(
            name = "主专注链",
            tier = FocusChainEntity.TIER_NORMAL,
            cue = "清净桌面，放下手机",
            defaultMode = FocusTimerSessionEntity.MODE_POMODORO,
            defaultDurationMinutes = 25,
            checkinGoalIdsJson = null,
            createdAt = now,
            updatedAt = now
        )
        val id = chainDao.upsertChain(created)
        created.copy(id = id)
    }

    suspend fun findChain(id: Long): FocusChainEntity? = chainDao.findChainById(id)

    suspend fun loadAllChains(): List<FocusChainEntity> = chainDao.loadAllChains()

    suspend fun saveChain(chain: FocusChainEntity): Long =
        chainDao.upsertChain(chain.copy(updatedAt = System.currentTimeMillis()))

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

    suspend fun ensureSeeded() {
        ensureDefaultChain()
        ensureDefaultCheckinGoal()
    }
}
