package com.example.focusreminder.ai

import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.TodoEntity
import com.google.gson.JsonObject
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalRegistryTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private class FakeBusinessStore {
        var nextTxId = 100L
        var nextEventId = 200L
        var nextTodoId = 300L

        val accounts = mutableListOf(
            BookAccountEntity(id = 1L, name = "微信", type = "WECHAT", sortOrder = 0, createdAt = 1L, updatedAt = 1L, syncId = "a1"),
            BookAccountEntity(id = 2L, name = "校园卡", type = "CAMPUS_CARD", sortOrder = 1, createdAt = 1L, updatedAt = 1L, syncId = "a2")
        )
        val categories = mutableListOf(
            BookCategoryEntity(id = 10L, name = "餐饮", kind = "EXPENSE", sortOrder = 0, builtIn = true, createdAt = 1L, updatedAt = 1L, syncId = "c1"),
            BookCategoryEntity(id = 11L, name = "工资", kind = "INCOME", sortOrder = 0, builtIn = true, createdAt = 1L, updatedAt = 1L, syncId = "c2")
        )

        val transactions = linkedMapOf<Long, BookTransactionEntity>()
        val events = linkedMapOf<Long, CalendarEventEntity>()
        val eventReminderOffsets = linkedMapOf<Long, Int?>()
        val todos = linkedMapOf<Long, TodoEntity>()
        val icsConflictTitles = mutableListOf<String>()
        var exactAlarmGranted = true
        var failNextTodoSave = false

        fun buildRegistry(): ProposalRegistry {
            val ledger = LedgerProposalHandler(
                loadAccounts = { accounts.toList() },
                loadCategories = { categories.toList() },
                findTransaction = { id -> transactions[id] },
                addTransaction = { type, amountCents, occurredAt, accountId, categoryId, merchant, note, mealTag ->
                    val id = ++nextTxId
                    transactions[id] = BookTransactionEntity(
                        id = id,
                        type = type,
                        amountCents = amountCents,
                        occurredAt = occurredAt,
                        accountId = accountId,
                        categoryId = categoryId,
                        merchant = merchant,
                        note = note,
                        source = "MANUAL",
                        dedupKey = "k-$id",
                        mealTag = mealTag,
                        createdAt = occurredAt,
                        updatedAt = occurredAt,
                        syncId = "s-$id"
                    )
                    id
                },
                updateTransaction = { id, type, amountCents, occurredAt, accountId, toAccountId, categoryId, merchant, note, mealTag ->
                    val cur = transactions[id] ?: return@LedgerProposalHandler false
                    transactions[id] = cur.copy(
                        type = type,
                        amountCents = amountCents,
                        occurredAt = occurredAt,
                        accountId = accountId,
                        toAccountId = toAccountId,
                        categoryId = categoryId,
                        merchant = merchant,
                        note = note,
                        mealTag = mealTag
                    )
                    true
                },
                deleteTransaction = { id -> transactions.remove(id) },
                zoneId = ZoneId.of("Asia/Shanghai")
            )

            val schedule = ScheduleProposalHandler(
                loadEvent = { id -> events[id] },
                loadAllEvents = { events.values.toList() },
                loadReminderOffset = { id -> eventReminderOffsets[id] },
                saveEvent = { input: CalendarEventInput ->
                    val id = if (input.id > 0L) input.id else ++nextEventId
                    events[id] = CalendarEventEntity(
                        id = id,
                        title = input.title,
                        allDay = input.allDay,
                        startAt = input.startAt,
                        endAt = input.endAt,
                        timeZoneId = "Asia/Shanghai",
                        location = input.location.ifBlank { null },
                        notes = input.notes.ifBlank { null },
                        categoryId = input.categoryId,
                        createdAt = 1L,
                        updatedAt = 2L,
                        syncId = "ev-$id",
                        strongReminderEnabled = input.strongReminderEnabled ?: false,
                        strongReminderColor = input.strongReminderColor?.ifBlank { null }
                    )
                    eventReminderOffsets[id] = input.reminderOffsetMinutes
                    id
                },
                deleteEvent = { id ->
                    events.remove(id)
                    eventReminderOffsets.remove(id)
                },
                findIcsConflictTitles = { _, _ -> icsConflictTitles.toList() },
                canScheduleExactAlarms = { exactAlarmGranted },
                zoneId = ZoneId.of("Asia/Shanghai")
            )

            val todo = TodoProposalHandler(
                findTodo = { id -> todos[id] },
                saveTodo = { entity ->
                    if (failNextTodoSave) {
                        failNextTodoSave = false
                        throw IllegalStateException("模拟待办写入失败")
                    }
                    val id = if (entity.id > 0L) entity.id else ++nextTodoId
                    todos[id] = entity.copy(id = id)
                    id
                },
                deleteTodo = { id -> todos.remove(id) },
                canScheduleExactAlarms = { exactAlarmGranted },
                zoneId = ZoneId.of("Asia/Shanghai")
            )

            return ProposalRegistry(listOf(ledger, schedule, todo))
        }
    }

    @Test
    fun `13A 并行校验检出日程撞车、精确闹钟权限缺失与未知类型降级`() = runBlocking {
        val store = FakeBusinessStore().apply {
            exactAlarmGranted = false
            icsConflictTitles += "大学化学实验"
            events[9L] = CalendarEventEntity(
                id = 9L,
                title = "物理答疑",
                startAt = 1_766_019_600_000L,
                endAt = 1_766_026_800_000L,
                timeZoneId = "Asia/Shanghai",
                createdAt = 1L,
                updatedAt = 1L,
                syncId = "ev-9"
            )
        }
        val registry = store.buildRegistry()

        val items = listOf(
            ProposalItem(
                id = "s1",
                type = "schedule",
                title = "临时讨论",
                payload = JsonObject().apply {
                    addProperty("startAt", 1_766_020_000_000L)
                    addProperty("endAt", 1_766_024_000_000L)
                    addProperty("reminderOffsetMinutes", 15)
                }
            ),
            ProposalItem(
                id = "t1",
                type = "todo",
                title = "交实验报告",
                payload = JsonObject().apply {
                    addProperty("startAt", 1_766_030_000_000L)
                }
            ),
            ProposalItem(
                id = "u1",
                type = "unknown_future_module",
                title = "未来扩展卡片"
            )
        )

        val results = registry.validateAll(items)
        val s1 = results["s1"]!!
        assertTrue(s1.canCommit)
        assertTrue(s1.warnings.any { it.code == ProposalWarning.CODE_SCHEDULE_CONFLICT && it.message.contains("大学化学实验") })
        assertTrue(s1.warnings.any { it.code == ProposalWarning.CODE_EXACT_ALARM_DENIED })

        val t1 = results["t1"]!!
        assertTrue(t1.canCommit)
        assertTrue(t1.warnings.any { it.code == ProposalWarning.CODE_EXACT_ALARM_DENIED })

        val u1 = results["u1"]!!
        assertFalse(u1.canCommit)
        assertTrue(u1.warnings.any { it.code == ProposalWarning.CODE_UNKNOWN_TYPE })
    }

    @Test
    fun `4A 批量写入三模块并支持 10A 方案 A 逆序回滚与跳转目标解析`() = runBlocking {
        val store = FakeBusinessStore()
        // 预先放一笔旧账单用于测试 update + 快照回滚
        store.transactions[50L] = BookTransactionEntity(
            id = 50L,
            type = "EXPENSE",
            amountCents = 1200L,
            occurredAt = 1_766_030_400_000L,
            accountId = 1L,
            categoryId = 10L,
            merchant = "旧商户",
            note = "旧备注",
            source = "MANUAL",
            dedupKey = "k-50",
            createdAt = 1L,
            updatedAt = 1L,
            syncId = "s-50"
        )
        val registry = store.buildRegistry()

        val items = listOf(
            ProposalItem(
                id = "p_ledger_new",
                type = "ledger",
                action = "create",
                title = "食堂午饭",
                payload = JsonObject().apply {
                    addProperty("amount", 18.5)
                    addProperty("accountName", "校园卡")
                    addProperty("categoryName", "餐饮")
                    addProperty("occurredAt", 1_766_030_400_000L) // 2025-12-18 12:00 Asia/Shanghai
                }
            ),
            ProposalItem(
                id = "p_ledger_upd",
                type = "ledger",
                action = "update",
                targetId = 50L,
                title = "新商户",
                payload = JsonObject().apply {
                    addProperty("amount", 25.0)
                    addProperty("note", "已修正")
                }
            ),
            ProposalItem(
                id = "p_sched",
                type = "schedule",
                title = "组会",
                payload = JsonObject().apply {
                    addProperty("startAt", 1_766_034_000_000L)
                    addProperty("endAt", 1_766_037_600_000L)
                }
            ),
            ProposalItem(
                id = "p_todo",
                type = "todo",
                title = "取快递",
                payload = JsonObject().apply {
                    addProperty("startAt", 1_766_040_000_000L)
                }
            ),
            ProposalItem(
                id = "p_unknown",
                type = "future_widget",
                title = "未知类型应跳过"
            )
        )

        val refs = registry.commitSelected(items, nowMillis = 1_766_030_400_000L)
        assertEquals(4, refs.size)
        assertEquals(2, store.transactions.size)
        assertEquals(2500L, store.transactions[50L]?.amountCents)
        assertEquals("新商户", store.transactions[50L]?.merchant)
        assertEquals(1, store.events.size)
        assertEquals(1, store.todos.size)

        val dest = registry.resolvePrimaryDestination(refs)
        assertNotNull(dest)
        assertEquals(AiContextTab.BOOKKEEPING.route, dest!!.route)
        assertNotNull(dest.dateIso)

        // 10A 方案 A 回滚：新建的三条全删，更新的 #50 恢复原始金额与商户
        registry.rollbackAll(refs)
        assertEquals(1, store.transactions.size)
        assertEquals(1200L, store.transactions[50L]?.amountCents)
        assertEquals("旧商户", store.transactions[50L]?.merchant)
        assertEquals("旧备注", store.transactions[50L]?.note)
        assertTrue(store.events.isEmpty())
        assertTrue(store.todos.isEmpty())
    }

    @Test
    fun `批量写入中途失败自动补偿已写入项`() = runBlocking {
        val store = FakeBusinessStore().apply {
            failNextTodoSave = true
        }
        val registry = store.buildRegistry()

        val items = listOf(
            ProposalItem(
                id = "p1",
                type = "ledger",
                title = "奶茶",
                payload = JsonObject().apply { addProperty("amount", 16.0) }
            ),
            ProposalItem(
                id = "p2",
                type = "todo",
                title = "会失败的待办"
            )
        )

        val failed = runCatching { registry.commitSelected(items, nowMillis = 1_766_030_400_000L) }
        assertTrue(failed.isFailure)
        assertTrue("首项已写入的账单应被补偿回滚", store.transactions.isEmpty())
    }

    @Test
    fun `支持本地时间字符串解析，且对过去时段的日程与待办给出 CODE_PAST_TIME 警示`() = runBlocking {
        // 固定当前时钟：2026-12-18 15:08 Asia/Shanghai
        val nowMillis = java.time.LocalDateTime.of(2026, 12, 18, 15, 8)
            .atZone(zone).toInstant().toEpochMilli()

        val schedule = ScheduleProposalHandler(
            loadEvent = { null },
            loadAllEvents = { emptyList() },
            loadReminderOffset = { null },
            saveEvent = { 1L },
            deleteEvent = {},
            findIcsConflictTitles = { _, _ -> emptyList() },
            canScheduleExactAlarms = { true },
            clock = { nowMillis },
            zoneId = zone
        )
        val todo = TodoProposalHandler(
            findTodo = { null },
            saveTodo = { 1L },
            deleteTodo = {},
            canScheduleExactAlarms = { true },
            clock = { nowMillis },
            zoneId = zone
        )
        val registry = ProposalRegistry(listOf(schedule, todo))

        val pastSchedule = ProposalItem(
            id = "s_past",
            type = "schedule",
            title = "午睡",
            payload = JsonObject().apply {
                addProperty("startAt", "2026-12-18 13:00")
                addProperty("endAt", "2026-12-18 14:00")
            }
        )
        val pastTodo = ProposalItem(
            id = "t_past",
            type = "todo",
            title = "写数学作业",
            payload = JsonObject().apply {
                addProperty("strategy", "TIME_POINT")
                addProperty("startAt", "2026-12-18 14:10")
            }
        )
        val futureSchedule = ProposalItem(
            id = "s_future",
            type = "schedule",
            title = "补觉",
            payload = JsonObject().apply {
                addProperty("startAt", "2026-12-18 15:20")
                addProperty("endAt", "2026-12-18 16:00")
            }
        )

        val res = registry.validateAll(listOf(pastSchedule, pastTodo, futureSchedule))
        assertTrue(res["s_past"]!!.warnings.any { it.code == ProposalWarning.CODE_PAST_TIME })
        assertTrue(res["t_past"]!!.warnings.any { it.code == ProposalWarning.CODE_PAST_TIME })
        assertTrue(res["s_future"]!!.warnings.none { it.code == ProposalWarning.CODE_PAST_TIME })

        // 验证 Prompt 注入当前真实时钟
        val prompt = AiChatPromptBuilder.buildSystemPrompt(
            config = AiEngineConfig(),
            contextModule = AiContextTab.CALENDAR,
            referenceDateIso = "2026-12-18",
            snapshot = null,
            nowMillis = nowMillis,
            zoneId = zone
        )
        assertTrue(prompt.contains("2026-12-18 15:08"))
        assertTrue(prompt.contains("严禁排在当前真实时间之前"))
    }
}
