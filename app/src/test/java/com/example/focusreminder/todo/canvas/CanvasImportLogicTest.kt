package com.example.focusreminder.todo.canvas

import com.example.focusreminder.core.database.TodoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课程作业导入纯函数层单测：过滤（未截止+已发布）、对账（新增/更新/保留完成状态）。
 */
class CanvasImportLogicTest {

    private val now = 1_000_000_000_000L

    private fun assignment(
        id: Long,
        due: Long?,
        published: Boolean = true,
        course: String = "高等数学"
    ) = CanvasImportLogic.CanvasAssignment(
        assignmentId = id,
        courseId = 100L,
        courseName = course,
        title = "作业$id",
        dueAtMillis = due,
        published = published
    )

    @Test
    fun `过滤已截止与未发布与无截止的作业`() {
        val plan = CanvasImportLogic.buildPlan(
            assignments = listOf(
                assignment(1, due = now + 1000),      // 保留
                assignment(2, due = now - 1000),      // 已截止 → 过滤
                assignment(3, due = now),             // 恰好等于 now → 过滤
                assignment(4, due = null),            // 无截止 → 过滤
                assignment(5, due = now + 1000, published = false) // 未发布 → 过滤
            ),
            existing = emptyList(),
            notifyStrong = true,
            now = now
        )
        assertEquals(1, plan.total)
        assertEquals("作业1", plan.inserts.single().title)
    }

    @Test
    fun `新作业生成强提醒待办并带 externalKey`() {
        val plan = CanvasImportLogic.buildPlan(
            assignments = listOf(assignment(7, due = now + 86_400_000)),
            existing = emptyList(),
            notifyStrong = true,
            now = now
        )
        val todo = plan.inserts.single()
        assertEquals("canvas:7", todo.externalKey)
        assertEquals(TodoEntity.STRATEGY_TIME_POINT, todo.strategy)
        assertEquals(TodoEntity.NOTIFY_STRONG, todo.notifyMode)
        assertEquals(now + 86_400_000, todo.startAt)
        assertEquals("高等数学", todo.notes)
    }

    @Test
    fun `弱提醒配置映射为 NORMAL`() {
        val plan = CanvasImportLogic.buildPlan(
            assignments = listOf(assignment(7, due = now + 86_400_000)),
            existing = emptyList(),
            notifyStrong = false,
            now = now
        )
        assertEquals(TodoEntity.NOTIFY_NORMAL, plan.inserts.single().notifyMode)
    }

    @Test
    fun `重复导入按 externalKey 更新且保留完成与启用状态`() {
        val existing = TodoEntity(
            id = 42L,
            title = "作业7（旧标题）",
            notes = "旧课程",
            strategy = TodoEntity.STRATEGY_TIME_POINT,
            startAt = now + 1000,
            notifyMode = TodoEntity.NOTIFY_NORMAL,
            completedAt = 123L,
            enabled = false,
            createdAt = 5L,
            externalKey = "canvas:7"
        )
        val plan = CanvasImportLogic.buildPlan(
            assignments = listOf(assignment(7, due = now + 2000, course = "线性代数")),
            existing = listOf(existing),
            notifyStrong = true,
            now = now
        )
        assertTrue(plan.inserts.isEmpty())
        val updated = plan.updates.single()
        assertEquals(42L, updated.id)
        assertEquals("作业7", updated.title)
        assertEquals("线性代数", updated.notes)
        assertEquals(now + 2000, updated.startAt)
        assertEquals(TodoEntity.NOTIFY_STRONG, updated.notifyMode)
        // 用户状态不丢
        assertEquals(123L, updated.completedAt)
        assertEquals(false, updated.enabled)
        assertEquals(5L, updated.createdAt)
    }

    @Test
    fun `本地手建待办无 externalKey 不会被误更新`() {
        val local = TodoEntity(
            id = 1L,
            title = "拿快递",
            strategy = TodoEntity.STRATEGY_TIME_POINT,
            startAt = now + 1000,
            createdAt = now
        )
        val plan = CanvasImportLogic.buildPlan(
            assignments = listOf(assignment(9, due = now + 3000)),
            existing = listOf(local),
            notifyStrong = true,
            now = now
        )
        assertEquals(1, plan.inserts.size)
        assertEquals(0, plan.updates.size)
        assertEquals("canvas:9", plan.inserts.single().externalKey)
        assertEquals(1L, local.id)
    }
}
