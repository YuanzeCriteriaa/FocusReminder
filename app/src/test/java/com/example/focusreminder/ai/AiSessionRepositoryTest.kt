package com.example.focusreminder.ai

import com.example.focusreminder.core.database.AiMessageDao
import com.example.focusreminder.core.database.AiMessageEntity
import com.example.focusreminder.core.database.AiSessionDao
import com.example.focusreminder.core.database.AiSessionEntity
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSessionRepositoryTest {

    private class FakeAiSessionDao : AiSessionDao {
        private val store = MutableStateFlow<LinkedHashMap<String, AiSessionEntity>>(linkedMapOf())

        override fun observeAll(): Flow<List<AiSessionEntity>> =
            store.map { it.values.sortedByDescending { s -> s.updatedAt } }

        override fun observeById(sessionId: String): Flow<AiSessionEntity?> =
            store.map { it[sessionId] }

        override suspend fun findById(sessionId: String): AiSessionEntity? = store.value[sessionId]

        override suspend fun upsert(session: AiSessionEntity) {
            val next = LinkedHashMap(store.value)
            next[session.id] = session
            store.value = next
        }

        override suspend fun updateContext(
            sessionId: String,
            contextModule: String?,
            referenceDate: String?,
            updatedAt: Long
        ) {
            val cur = store.value[sessionId] ?: return
            upsert(cur.copy(contextModule = contextModule, referenceDate = referenceDate, updatedAt = updatedAt))
        }

        override suspend fun updateStreamingState(sessionId: String, isStreaming: Boolean, updatedAt: Long) {
            val cur = store.value[sessionId] ?: return
            upsert(cur.copy(isStreaming = isStreaming, updatedAt = updatedAt))
        }

        override suspend fun updatePendingFlag(sessionId: String, hasPending: Boolean, updatedAt: Long) {
            val cur = store.value[sessionId] ?: return
            upsert(cur.copy(hasPendingProposals = hasPending, updatedAt = updatedAt))
        }

        override suspend fun clearAllStreamingFlags(updatedAt: Long): Int {
            var count = 0
            val next = LinkedHashMap(store.value)
            next.forEach { (k, v) ->
                if (v.isStreaming) {
                    next[k] = v.copy(isStreaming = false, updatedAt = updatedAt)
                    count++
                }
            }
            store.value = next
            return count
        }

        override suspend fun deleteById(sessionId: String) {
            val next = LinkedHashMap(store.value)
            next.remove(sessionId)
            store.value = next
        }

        override suspend fun count(): Int = store.value.size
    }

    private class FakeAiMessageDao : AiMessageDao {
        private val store = MutableStateFlow<LinkedHashMap<String, AiMessageEntity>>(linkedMapOf())

        override fun observeBySession(sessionId: String): Flow<List<AiMessageEntity>> =
            store.map { map ->
                map.values.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
            }

        override suspend fun loadBySession(sessionId: String): List<AiMessageEntity> =
            store.value.values.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }

        override suspend fun findById(messageId: String): AiMessageEntity? = store.value[messageId]

        override suspend fun upsert(message: AiMessageEntity) {
            val next = LinkedHashMap(store.value)
            next[message.id] = message
            store.value = next
        }

        override suspend fun updateStreamingContent(messageId: String, content: String, updatedAt: Long) {
            val cur = store.value[messageId] ?: return
            upsert(cur.copy(content = content, updatedAt = updatedAt))
        }

        override suspend fun finalizeMessage(
            messageId: String,
            content: String,
            status: String,
            errorMessage: String?,
            proposalsJson: String?,
            proposalStatus: String?,
            updatedAt: Long
        ) {
            val cur = store.value[messageId] ?: return
            upsert(
                cur.copy(
                    content = content,
                    status = status,
                    errorMessage = errorMessage,
                    proposalsJson = proposalsJson,
                    proposalStatus = proposalStatus,
                    updatedAt = updatedAt
                )
            )
        }

        override suspend fun updateProposalsJson(messageId: String, proposalsJson: String, updatedAt: Long) {
            val cur = store.value[messageId] ?: return
            upsert(cur.copy(proposalsJson = proposalsJson, updatedAt = updatedAt))
        }

        override suspend fun updateProposalCommitState(
            messageId: String,
            proposalStatus: String,
            committedRefsJson: String?,
            updatedAt: Long
        ) {
            val cur = store.value[messageId] ?: return
            upsert(cur.copy(proposalStatus = proposalStatus, committedRefsJson = committedRefsJson, updatedAt = updatedAt))
        }

        override suspend fun supersedePendingMessages(
            sessionId: String,
            excludeMessageId: String,
            updatedAt: Long
        ): Int {
            var count = 0
            val next = LinkedHashMap(store.value)
            next.forEach { (k, v) ->
                if (v.sessionId == sessionId &&
                    v.id != excludeMessageId &&
                    v.proposalStatus == AiMessageEntity.PROPOSAL_PENDING
                ) {
                    next[k] = v.copy(proposalStatus = AiMessageEntity.PROPOSAL_SUPERSEDED, updatedAt = updatedAt)
                    count++
                }
            }
            store.value = next
            return count
        }

        override suspend fun countPendingProposals(sessionId: String): Int =
            store.value.values.count {
                it.sessionId == sessionId && it.proposalStatus == AiMessageEntity.PROPOSAL_PENDING
            }

        override suspend fun markZombieStreamingMessagesAsInterrupted(
            errorMessage: String,
            updatedAt: Long
        ): Int {
            var count = 0
            val next = LinkedHashMap(store.value)
            next.forEach { (k, v) ->
                if (v.status == AiMessageEntity.STATUS_STREAMING) {
                    next[k] = v.copy(
                        status = AiMessageEntity.STATUS_ERROR,
                        errorMessage = errorMessage,
                        updatedAt = updatedAt
                    )
                    count++
                }
            }
            store.value = next
            return count
        }

        override suspend fun deleteBySession(sessionId: String) {
            val next = LinkedHashMap(store.value)
            next.entries.removeIf { it.value.sessionId == sessionId }
            store.value = next
        }

        override suspend fun count(): Int = store.value.size
    }

    private fun buildLedgerRegistry(transactions: LinkedHashMap<Long, BookTransactionEntity>): ProposalRegistry {
        var seq = 100L
        val accounts = listOf(
            BookAccountEntity(id = 1L, name = "微信", type = "WECHAT", sortOrder = 0, createdAt = 1L, updatedAt = 1L, syncId = "a1")
        )
        val categories = listOf(
            BookCategoryEntity(id = 10L, name = "餐饮", kind = "EXPENSE", sortOrder = 0, builtIn = true, createdAt = 1L, updatedAt = 1L, syncId = "c1")
        )
        val handler = LedgerProposalHandler(
            loadAccounts = { accounts },
            loadCategories = { categories },
            findTransaction = { id -> transactions[id] },
            addTransaction = { type, cents, at, accId, catId, merchant, note, meal ->
                val id = ++seq
                transactions[id] = BookTransactionEntity(
                    id = id,
                    type = type,
                    amountCents = cents,
                    occurredAt = at,
                    accountId = accId,
                    categoryId = catId,
                    merchant = merchant,
                    note = note,
                    source = "MANUAL",
                    dedupKey = "k-$id",
                    mealTag = meal,
                    createdAt = at,
                    updatedAt = at,
                    syncId = "s-$id"
                )
                id
            },
            updateTransaction = { id, type, cents, at, accId, toAccId, catId, merchant, note, meal ->
                val cur = transactions[id] ?: return@LedgerProposalHandler false
                transactions[id] = cur.copy(
                    type = type,
                    amountCents = cents,
                    occurredAt = at,
                    accountId = accId,
                    toAccountId = toAccId,
                    categoryId = catId,
                    merchant = merchant,
                    note = note,
                    mealTag = meal
                )
                true
            },
            deleteTransaction = { id -> transactions.remove(id) },
            zoneId = ZoneId.of("Asia/Shanghai")
        )
        return ProposalRegistry(listOf(handler))
    }

    @Test
    fun `7A 退出对话页不掐断并在后台落库且发射 12A 通知事件`() = runBlocking {
        val sessionDao = FakeAiSessionDao()
        val messageDao = FakeAiMessageDao()
        val txs = linkedMapOf<Long, BookTransactionEntity>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val releaseStream = CompletableDeferred<Unit>()
        var clockValue = 1_766_030_000_000L

        val repo = AiSessionRepository(
            sessionDao = sessionDao,
            messageDao = messageDao,
            proposalRegistry = buildLedgerRegistry(txs),
            applicationScope = scope,
            loadConfig = { AiEngineConfig("https://api.example.com/v1", "k", "m") },
            buildContextBundle = { _, _ -> AiPromptContextBundle(snapshot = null) },
            streamChatExecutor = { _, _, _, onDelta ->
                onDelta("记好了午餐 ")
                releaseStream.await()
                onDelta("18 元。\n${AiStreamParser.DELIMITER_START}\n")
                onDelta("""{"version":1,"proposals":[{"id":"p1","type":"ledger","title":"食堂","payload":{"amount":18.0}}]}""")
                Result.success("done")
            },
            clock = { clockValue += 10L; clockValue },
            zoneId = ZoneId.of("Asia/Shanghai")
        )

        val events = mutableListOf<AiBackgroundCompletionEvent>()
        val collectJob = launch(start = CoroutineStart.UNDISPATCHED) {
            repo.backgroundCompletionEvents.collect { events += it }
        }

        // 6B：发消息前会话表为空
        assertEquals(0, sessionDao.count())

        val sid = repo.sendMessage(
            sessionId = null,
            userText = "中午食堂吃了 18 块",
            contextModule = AiContextTab.BOOKKEEPING
        )
        repo.setActiveVisibleSessionId(sid)
        assertEquals(1, sessionDao.count())
        assertTrue(sessionDao.findById(sid)!!.isStreaming)

        // 模拟用户点 × 离开对话页
        repo.setActiveVisibleSessionId(null)
        releaseStream.complete(Unit)

        // 等待后台流式完成
        repeat(50) {
            if (!repo.isSessionStreaming(sid)) return@repeat
            delay(20)
        }

        val session = sessionDao.findById(sid)!!
        assertFalse(session.isStreaming)
        assertTrue(session.hasPendingProposals)

        val msgs = messageDao.loadBySession(sid)
        assertEquals(2, msgs.size)
        val assistant = msgs[1]
        assertEquals(AiMessageEntity.STATUS_COMPLETED, assistant.status)
        assertEquals("记好了午餐 18 元。", assistant.content)
        assertEquals(AiMessageEntity.PROPOSAL_PENDING, assistant.proposalStatus)
        assertNotNull(assistant.proposalsJson)

        delay(40)
        assertEquals(1, events.size)
        assertTrue(events[0].isSuccess)
        assertEquals(sid, events[0].sessionId)
        assertTrue(events[0].hasPendingProposals)

        collectJob.cancel()
        scope.cancel()
    }

    @Test
    fun `9A 追改新提案自动将旧 PENDING 置为 SUPERSEDED，并验证 4A 编辑写入与 10A 撤销回滚`() = runBlocking {
        val sessionDao = FakeAiSessionDao()
        val messageDao = FakeAiMessageDao()
        val txs = linkedMapOf<Long, BookTransactionEntity>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var turnCount = 0
        var clockValue = 1_766_030_000_000L

        val repo = AiSessionRepository(
            sessionDao = sessionDao,
            messageDao = messageDao,
            proposalRegistry = buildLedgerRegistry(txs),
            applicationScope = scope,
            loadConfig = { AiEngineConfig("https://api.example.com/v1", "k", "m") },
            buildContextBundle = { _, _ -> AiPromptContextBundle(snapshot = null) },
            streamChatExecutor = { _, _, _, onDelta ->
                turnCount++
                val amount = if (turnCount == 1) 18.0 else 22.0
                onDelta("第 $turnCount 轮结果。\n${AiStreamParser.DELIMITER_START}\n")
                onDelta("""{"version":1,"proposals":[{"id":"p$turnCount","type":"ledger","title":"午饭","payload":{"amount":$amount}}]}""")
                Result.success("done")
            },
            clock = { clockValue += 10L; clockValue },
            zoneId = ZoneId.of("Asia/Shanghai")
        )

        val sid = repo.sendMessage(null, "午饭 18 元", AiContextTab.BOOKKEEPING)
        repo.setActiveVisibleSessionId(sid)
        while (repo.isSessionStreaming(sid)) delay(10)

        // 第二轮追改
        repo.sendMessage(sid, "改成 22 元", AiContextTab.BOOKKEEPING)
        while (repo.isSessionStreaming(sid)) delay(10)

        val msgs = messageDao.loadBySession(sid)
        assertEquals(4, msgs.size)
        val firstAssistant = msgs[1]
        val secondAssistant = msgs[3]

        assertEquals(AiMessageEntity.PROPOSAL_SUPERSEDED, firstAssistant.proposalStatus)
        assertEquals(AiMessageEntity.PROPOSAL_PENDING, secondAssistant.proposalStatus)
        assertTrue(sessionDao.findById(sid)!!.hasPendingProposals)

        // 4A 单行微调并即时落库：把金额从 22 改为 25
        val env = ProposalEnvelopeCodec.decodeEnvelope(secondAssistant.proposalsJson)!!
        val edited = env.proposals[0].withPayload { addProperty("amount", 25.0) }
        val editRes = repo.updateProposalItem(secondAssistant.id, edited)
        assertTrue(editRes.isSuccess)

        // 4A 批量确认写入
        val commitRes = repo.commitMessageProposals(secondAssistant.id)
        assertTrue(commitRes.isSuccess)
        val outcome = commitRes.getOrThrow()
        assertEquals(1, outcome.committedRefs.size)
        assertEquals(AiContextTab.BOOKKEEPING.route, outcome.primaryDestination?.route)
        assertEquals(1, txs.size)
        assertEquals(2500L, txs.values.first().amountCents)
        assertEquals(AiMessageEntity.PROPOSAL_COMMITTED, messageDao.findById(secondAssistant.id)!!.proposalStatus)
        assertFalse(sessionDao.findById(sid)!!.hasPendingProposals)

        // 10A 方案 A 撤销回滚：删掉业务账单，解锁回 PENDING
        val rollbackRes = repo.rollbackCommittedProposals(secondAssistant.id)
        assertTrue(rollbackRes.isSuccess)
        assertTrue(txs.isEmpty())
        val unlocked = messageDao.findById(secondAssistant.id)!!
        assertEquals(AiMessageEntity.PROPOSAL_PENDING, unlocked.proposalStatus)
        assertNull(unlocked.committedRefsJson)
        assertTrue(sessionDao.findById(sid)!!.hasPendingProposals)

        scope.cancel()
    }

    @Test
    fun `5A 主动停止生成标记 CANCELLED 且不弹后台横幅，启动清理僵尸 STREAMING 态`() = runBlocking {
        val sessionDao = FakeAiSessionDao()
        val messageDao = FakeAiMessageDao()
        val txs = linkedMapOf<Long, BookTransactionEntity>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val firstDeltaSent = CompletableDeferred<Unit>()
        var clockValue = 1_766_030_000_000L

        val repo = AiSessionRepository(
            sessionDao = sessionDao,
            messageDao = messageDao,
            proposalRegistry = buildLedgerRegistry(txs),
            applicationScope = scope,
            loadConfig = { AiEngineConfig("https://api.example.com/v1", "k", "m") },
            buildContextBundle = { _, _ -> AiPromptContextBundle(snapshot = null) },
            streamChatExecutor = { _, _, _, onDelta ->
                onDelta("部分已生成内容")
                firstDeltaSent.complete(Unit)
                delay(10_000)
                Result.success("never")
            },
            clock = { clockValue += 10L; clockValue },
            zoneId = ZoneId.of("Asia/Shanghai")
        )

        val events = mutableListOf<AiBackgroundCompletionEvent>()
        val collectJob = launch(start = CoroutineStart.UNDISPATCHED) {
            repo.backgroundCompletionEvents.collect { events += it }
        }

        val sid = repo.sendMessage(null, "帮我写个长计划", AiContextTab.CALENDAR)
        firstDeltaSent.await()
        repo.stopStreaming(sid)

        val msgs = messageDao.loadBySession(sid)
        assertEquals(AiMessageEntity.STATUS_CANCELLED, msgs[1].status)
        assertEquals("部分已生成内容", msgs[1].content)
        assertFalse(sessionDao.findById(sid)!!.isStreaming)
        delay(30)
        assertTrue("用户主动停止不应触发后台完成横幅", events.isEmpty())

        // 模拟进程被杀遗留僵尸态，验证启动清理
        sessionDao.upsert(
            AiSessionEntity(
                id = "zombie-s",
                title = "僵尸会话",
                isStreaming = true,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        messageDao.upsert(
            AiMessageEntity(
                id = "zombie-m",
                sessionId = "zombie-s",
                role = AiMessageEntity.ROLE_ASSISTANT,
                content = "半截输出",
                status = AiMessageEntity.STATUS_STREAMING,
                createdAt = 2L,
                updatedAt = 2L
            )
        )

        val cleaned = repo.cleanupZombieStreamingStates()
        assertEquals(1, cleaned)
        assertFalse(sessionDao.findById("zombie-s")!!.isStreaming)
        val zombieMsg = messageDao.findById("zombie-m")!!
        assertEquals(AiMessageEntity.STATUS_ERROR, zombieMsg.status)
        assertEquals(AiSessionRepository.ZOMBIE_INTERRUPTED_MESSAGE, zombieMsg.errorMessage)

        collectJob.cancel()
        scope.cancel()
    }
}
