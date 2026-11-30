package com.example.focusreminder.todo.data

import com.example.focusreminder.core.database.TodoEntity
import java.util.concurrent.TimeUnit

/**
 * 待办触发时刻的纯计算逻辑。
 * 间隔从触发时刻（startAt）起算：08:00 + 每 6 小时 → 08:00/14:00/20:00/02:00 循环。
 */
object TodoPolicy {

    /** startAt 之后（不含 startAt 本身）的第一个间隔触发点。 */
    fun nextIntervalSlot(
        startAt: Long,
        intervalCount: Int,
        intervalUnit: String,
        after: Long
    ): Long {
        val stepMillis = when (intervalUnit) {
            TodoEntity.UNIT_DAY -> TimeUnit.DAYS.toMillis(1)
            else -> TimeUnit.HOURS.toMillis(1)
        } * intervalCount.coerceAtLeast(1)
        if (after < startAt) return startAt
        val steps = (after - startAt) / stepMillis + 1
        return startAt + steps * stepMillis
    }

    /**
     * 窗口策略是否已经结束。免扰顺延后可能跨过窗口结束时刻，此时不应再补发通知。
     */
    fun windowExpired(todo: TodoEntity, at: Long): Boolean =
        todo.strategy == TodoEntity.STRATEGY_WINDOW &&
            todo.endAt != null &&
            at >= todo.endAt!!

    /**
     * 计算待办的下一次应触发时刻（不含免扰调整）。
     * 已完成/停用/窗口已结束/时间点已过 → null（无需再提醒）。
     */
    fun nextFireAt(todo: TodoEntity, now: Long): Long? {
        if (!todo.enabled || todo.completedAt != null) return null
        return when (todo.strategy) {
            TodoEntity.STRATEGY_TIME_POINT ->
                if (now < todo.startAt) todo.startAt else null

            TodoEntity.STRATEGY_WINDOW ->
                // 窗口内常驻由通知机制保证，闹钟只负责窗口开始的提示；
                // 窗口结束的自动撤除由调度器单独安排。
                if (now < todo.startAt) todo.startAt else null

            TodoEntity.STRATEGY_INTERVAL -> {
                val count = todo.intervalCount ?: return null
                val unit = todo.intervalUnit ?: return null
                val next = nextIntervalSlot(todo.startAt, count, unit, now)
                // 间隔策略无固定结束；如设了 endAt（预留），到点即停。
                if (todo.endAt != null && next > todo.endAt) null else next
            }

            else -> null
        }
    }
}
