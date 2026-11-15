package com.example.focusreminder.todo.canvas

import com.example.focusreminder.core.database.TodoEntity

/**
 * 课程作业导入纯函数层（无 Android 依赖，可单测）。
 * 把 Canvas API 返回的作业与现有 todo 对账：按 externalKey 匹配，
 * 已有则更新标题/课程/截止时间/提醒强度（保留完成状态与启用状态），没有则新建。
 * 过滤口径：仅未截止（dueAt > now）且已发布的作业。
 */
object CanvasImportLogic {

    /** Canvas 作业（已从 JSON 展平，附带课程名）。 */
    data class CanvasAssignment(
        val assignmentId: Long,
        val courseId: Long,
        val courseName: String,
        val title: String,
        val dueAtMillis: Long?,
        val published: Boolean
    )

    data class ImportPlan(
        val inserts: List<TodoEntity>,
        val updates: List<TodoEntity>
    ) {
        val total: Int get() = inserts.size + updates.size
    }

    const val EXTERNAL_KEY_PREFIX = "canvas:"

    fun externalKey(assignmentId: Long): String = EXTERNAL_KEY_PREFIX + assignmentId

    /** 过滤未截止 + 生成对账计划。now 由调用方传入，保证纯函数可测。 */
    fun buildPlan(
        assignments: List<CanvasAssignment>,
        existing: List<TodoEntity>,
        notifyStrong: Boolean,
        now: Long
    ): ImportPlan {
        val notifyMode =
            if (notifyStrong) TodoEntity.NOTIFY_STRONG else TodoEntity.NOTIFY_NORMAL
        val byExternalKey = existing.associateBy { it.externalKey }
        val inserts = mutableListOf<TodoEntity>()
        val updates = mutableListOf<TodoEntity>()
        assignments.forEach { a ->
            val due = a.dueAtMillis ?: return@forEach
            if (!a.published || due <= now) return@forEach
            val key = externalKey(a.assignmentId)
            val match = byExternalKey[key]
            if (match != null) {
                updates.add(
                    match.copy(
                        title = a.title,
                        notes = a.courseName,
                        strategy = TodoEntity.STRATEGY_TIME_POINT,
                        startAt = due,
                        notifyMode = notifyMode
                    )
                )
            } else {
                inserts.add(
                    TodoEntity(
                        title = a.title,
                        notes = a.courseName,
                        strategy = TodoEntity.STRATEGY_TIME_POINT,
                        startAt = due,
                        notifyMode = notifyMode,
                        createdAt = now,
                        externalKey = key
                    )
                )
            }
        }
        return ImportPlan(inserts = inserts, updates = updates)
    }
}
