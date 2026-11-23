package com.example.focusreminder.assignment.data

import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 作业+截止汇总纯函数层（无 Android 依赖，可单测）。
 * 汇总常驻通知口径：只统计「未完成且未过期」的条目（已过期的已经弹过一次强提醒，
 * 不再回到常驻，避免过期条目永久霸占通知栏）；完成/过期的留在日历列表里展示。
 * 截止侧（v2.9.11 轻量并入）：勾选「进常驻汇总」(summaryEnabled) 且非全天（有具体
 * 时刻）才进；分区展示——作业一组在前、截止一组在后，两组间插分隔行。
 */
object AssignmentLogic {

    /** 汇总通知明细行（BigTextStyle 用）：id=作业 id / 截止 taskId / 分隔行=-1。 */
    data class SummaryRow(
        val itemId: Long,
        val text: String
    )

    data class SummaryModel(
        /** 未完成且未过期的数量；0 表示无需常驻（撤掉汇总通知）。 */
        val pendingCount: Int,
        /** 通知标题行文案，pendingCount=0 时为 null。 */
        val headline: String?,
        /** 展开明细行（作业组在前、截止组在后，组内按截止时间升序，全部展示不设上限）。 */
        val rows: List<SummaryRow>
    )

    /** 截止组分隔行（两组都有明细时才插入）。 */
    private val TASK_SEPARATOR = SummaryRow(-1L, "── 截止 ──")

    fun isOverdue(dueAt: Long, completedAt: Long?, now: Long): Boolean =
        completedAt == null && dueAt <= now

    fun formatDue(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .withZone(zone)
            .format(Instant.ofEpochMilli(millis))

    /** 课程名展示缩短：取「|」前的中文名并限长，避免通知行被长课名占满。 */
    fun shortCourse(course: String?): String {
        val raw = course?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val name = raw.substringBefore("|").trim()
        return if (name.length <= 16) name else name.take(15) + "…"
    }

    fun rowText(title: String, course: String?, dueAt: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val c = shortCourse(course)
        val prefix = if (c.isEmpty()) "" else "[$c] "
        return "$prefix$title · 截止 ${formatDue(dueAt, zone)}"
    }

    fun buildSummary(
        assignments: List<AssignmentEntity>,
        summaryTasks: List<CalendarTaskEntity>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): SummaryModel {
        val pendingAssignments = assignments
            .filter { it.completedAt == null && it.dueAt > now }
            .sortedBy { it.dueAt }
        val pendingTasks = summaryTasks
            .mapNotNull { task ->
                val due = task.dueAt
                if (task.summaryEnabled && task.completedAt == null && !task.allDay &&
                    due != null && due > now
                ) task to due else null
            }
            .sortedBy { it.second }
        val total = pendingAssignments.size + pendingTasks.size
        if (total == 0) {
            return SummaryModel(0, null, emptyList())
        }

        val (nearestTitle, nearestDue) = when {
            pendingTasks.isEmpty() ->
                pendingAssignments.first().title to pendingAssignments.first().dueAt
            pendingAssignments.isEmpty() ->
                pendingTasks.first().first.title to pendingTasks.first().second
            pendingAssignments.first().dueAt <= pendingTasks.first().second ->
                pendingAssignments.first().title to pendingAssignments.first().dueAt
            else -> pendingTasks.first().first.title to pendingTasks.first().second
        }
        val rows = buildList {
            pendingAssignments.forEach {
                add(SummaryRow(it.id, rowText(it.title, it.course, it.dueAt, zone)))
            }
            if (pendingAssignments.isNotEmpty() && pendingTasks.isNotEmpty()) add(TASK_SEPARATOR)
            pendingTasks.forEach { (task, due) ->
                add(SummaryRow(task.id, rowText(task.title, null, due, zone)))
            }
        }
        return SummaryModel(
            pendingCount = total,
            headline = "未完成 $total 项 · 最近：$nearestTitle " + formatDue(nearestDue, zone),
            rows = rows
        )
    }
}
