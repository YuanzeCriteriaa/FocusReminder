package com.example.focusreminder.assignment.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 作业模块纯函数层（无 Android 依赖，可单测）。
 * 汇总常驻通知口径：只统计「未完成且未过期」的作业（已过期的已经弹过一次强提醒，
 * 不再回到常驻，避免过期作业永久霸占通知栏）；完成/过期的留在日历列表里展示。
 */
object AssignmentLogic {

    /** 汇总通知明细行（InboxStyle 用）。 */
    data class SummaryRow(
        val assignmentId: Long,
        val text: String
    )

    data class SummaryModel(
        /** 未完成且未过期的数量；0 表示无需常驻（撤掉汇总通知）。 */
        val pendingCount: Int,
        /** 通知标题行文案，pendingCount=0 时为 null。 */
        val headline: String?,
        /** 展开明细行（按截止时间升序，全部展示不设上限）。 */
        val rows: List<SummaryRow>
    )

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
        assignments: List<com.example.focusreminder.core.database.AssignmentEntity>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): SummaryModel {
        val pending = assignments
            .filter { it.completedAt == null && it.dueAt > now }
            .sortedBy { it.dueAt }
        if (pending.isEmpty()) {
            return SummaryModel(0, null, emptyList())
        }
        val nearest = pending.first()
        return SummaryModel(
            pendingCount = pending.size,
            headline = "未完成作业 ${pending.size} 个 · 最近：${nearest.title} " +
                formatDue(nearest.dueAt, zone),
            rows = pending.map {
                SummaryRow(it.id, rowText(it.title, it.course, it.dueAt, zone))
            }
        )
    }
}
