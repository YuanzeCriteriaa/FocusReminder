package com.example.focusreminder.assignment.data

import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * 作业+截止汇总纯函数单测：过期口径、汇总分档、双源分区、截止过滤、明细行、空态。
 */
class AssignmentLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    // 固定「现在」：2026-11-16 12:00 +08:00
    private val now = java.time.LocalDateTime.of(2026, 11, 16, 12, 0)
        .atZone(zone).toInstant().toEpochMilli()

    private fun assignment(
        id: Long,
        title: String,
        dueAt: Long,
        completedAt: Long? = null,
        course: String? = "高等数学"
    ) = AssignmentEntity(
        id = id, title = title, course = course, dueAt = dueAt,
        completedAt = completedAt, createdAt = now, updatedAt = now
    )

    private fun task(
        id: Long,
        title: String,
        dueAt: Long?,
        summaryEnabled: Boolean = true,
        allDay: Boolean = false,
        completedAt: Long? = null
    ) = CalendarTaskEntity(
        id = id, title = title, allDay = allDay, dueAt = dueAt,
        completedAt = completedAt, summaryEnabled = summaryEnabled,
        createdAt = now, updatedAt = now, syncId = "t$id"
    )

    @Test
    fun `过期口径——未完成且到点即过期，完成的不算`() {
        assertTrue(AssignmentLogic.isOverdue(now - 1, null, now))
        assertTrue(AssignmentLogic.isOverdue(now, null, now))
        assertFalse(AssignmentLogic.isOverdue(now - 1, now - 100, now))
        assertFalse(AssignmentLogic.isOverdue(now + 1, null, now))
    }

    @Test
    fun `汇总只统计未完成未过期并按截止升序`() {
        val model = AssignmentLogic.buildSummary(
            assignments = listOf(
                assignment(1, "甲", now + 100_000),
                assignment(2, "乙", now + 50_000),
                assignment(3, "丙", now - 50_000),            // 已过期 → 不进常驻
                assignment(4, "丁", now + 200_000, completedAt = now), // 已完成 → 不进
            ),
            summaryTasks = emptyList(),
            now = now,
            zone = zone
        )
        assertEquals(2, model.pendingCount)
        assertTrue(model.headline!!.contains("2 项"))
        assertTrue(model.headline!!.contains("乙"))
        assertEquals(listOf("乙", "甲"), model.rows.map { it.text.substringBefore(" · 截止").substringAfterLast(" ") })
    }

    @Test
    fun `截止分区——作业组在前截止组在后中间插分隔行`() {
        val model = AssignmentLogic.buildSummary(
            assignments = listOf(assignment(1, "作业甲", now + 200_000, course = null)),
            summaryTasks = listOf(
                task(11, "截止乙", now + 50_000),
                task(12, "截止丙", now + 100_000)
            ),
            now = now,
            zone = zone
        )
        assertEquals(3, model.pendingCount)
        // 最近 = 双源混排最近的截止乙
        assertTrue(model.headline!!.contains("3 项"))
        assertTrue(model.headline!!.contains("截止乙"))
        assertEquals(
            listOf("作业甲", "── 截止 ──", "截止乙", "截止丙"),
            model.rows.map { it.text.substringBefore(" · 截止") }
        )
        // 分隔行 id=-1，截止行 id=taskId
        assertEquals(11L, model.rows[2].itemId)
    }

    @Test
    fun `仅有截止组时不加分隔行`() {
        val model = AssignmentLogic.buildSummary(
            assignments = emptyList(),
            summaryTasks = listOf(task(11, "截止甲", now + 50_000)),
            now = now,
            zone = zone
        )
        assertEquals(1, model.rows.size)
        assertFalse(model.rows.any { it.itemId == -1L })
        assertTrue(model.rows.single().text.startsWith("截止甲 · 截止 "))
    }

    @Test
    fun `截止过滤——全天未勾开关已完成已过期不进`() {
        val model = AssignmentLogic.buildSummary(
            assignments = emptyList(),
            summaryTasks = listOf(
                task(1, "全天截止", now + 50_000, allDay = true),          // 全天无时刻 → 不进
                task(2, "未勾开关", now + 50_000, summaryEnabled = false),  // 开关关 → 不进
                task(3, "已完成", now + 50_000, completedAt = now),         // 已完成 → 不进
                task(4, "已过期", now - 50_000),                            // 已过期 → 不进
                task(5, "正常", now + 50_000)
            ),
            now = now,
            zone = zone
        )
        assertEquals(1, model.pendingCount)
        assertEquals(listOf("正常"), model.rows.map { it.text.substringBefore(" · 截止") })
    }

    @Test
    fun `明细行带缩短课程名与截止格式`() {
        val model = AssignmentLogic.buildSummary(
            assignments = listOf(assignment(9, "Lab 报告", now + 86_400_000)),
            summaryTasks = emptyList(),
            now = now,
            zone = zone
        )
        val row = model.rows.single()
        assertTrue(row.text.startsWith("[高等数学] Lab 报告 · 截止 "))
        assertTrue(row.text.contains("11-17 12:00"))
    }

    @Test
    fun `长课名取竖线前中文名并限长`() {
        val text = AssignmentLogic.rowText(
            "Lab 9", "大学化学实验Ⅰ|General Chemistry Laboratory Ⅰ", now + 1000, zone
        )
        assertTrue(text.startsWith("[大学化学实验Ⅰ] Lab 9 · 截止 "))
        assertFalse(text.contains("General Chemistry"))
        val long = AssignmentLogic.shortCourse("一门特别特别特别特别特别长的课程名称超限")
        assertTrue(long.length <= 16)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun `无课名的作业行不带方括号`() {
        val model = AssignmentLogic.buildSummary(
            assignments = listOf(assignment(1, "小测", now + 1000, course = null)),
            summaryTasks = emptyList(),
            now = now,
            zone = zone
        )
        assertTrue(model.rows.single().text.startsWith("小测 · 截止 "))
    }

    @Test
    fun `明细行不设上限——全部未完成条目都展示`() {
        val many = (1L..7L).map { assignment(it, "作业$it", now + it * 100_000) }
        val model = AssignmentLogic.buildSummary(many, emptyList(), now, zone)
        assertEquals(7, model.pendingCount)
        assertEquals(7, model.rows.size)
    }

    @Test
    fun `空态——全部完成或过期时 headline 为 null`() {
        val model = AssignmentLogic.buildSummary(
            assignments = listOf(
                assignment(1, "甲", now - 1000),
                assignment(2, "乙", now + 1000, completedAt = now)
            ),
            summaryTasks = listOf(task(11, "截止", now - 1000)),
            now = now,
            zone = zone
        )
        assertEquals(0, model.pendingCount)
        assertNull(model.headline)
        assertTrue(model.rows.isEmpty())
    }
}
