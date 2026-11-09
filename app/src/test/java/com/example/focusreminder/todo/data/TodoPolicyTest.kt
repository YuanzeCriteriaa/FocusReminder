package com.example.focusreminder.todo.data

import com.example.focusreminder.core.database.TodoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class TodoPolicyTest {

    private val hour = TimeUnit.HOURS.toMillis(1)
    private val day = TimeUnit.DAYS.toMillis(1)
    private val anchor = 1_000_000_000_000L

    @Test
    fun nextIntervalSlotStartsAtAnchor() {
        assertEquals(
            anchor,
            TodoPolicy.nextIntervalSlot(anchor, 6, TodoEntity.UNIT_HOUR, after = anchor - 1)
        )
    }

    @Test
    fun nextIntervalSlotStepsFromAnchor() {
        // 08:00 起、每 6 小时：锚点 + 6h 是 after=锚点+1h 之后的第一个触发点
        assertEquals(
            anchor + 6 * hour,
            TodoPolicy.nextIntervalSlot(anchor, 6, TodoEntity.UNIT_HOUR, after = anchor + hour)
        )
        // after 恰在某个触发点上 → 下一个
        assertEquals(
            anchor + 12 * hour,
            TodoPolicy.nextIntervalSlot(anchor, 6, TodoEntity.UNIT_HOUR, after = anchor + 6 * hour)
        )
    }

    @Test
    fun dayIntervalUses24hSteps() {
        assertEquals(
            anchor + 3 * day,
            TodoPolicy.nextIntervalSlot(anchor, 3, TodoEntity.UNIT_DAY, after = anchor + 2 * day + 1)
        )
    }

    @Test
    fun timePointFiresOnlyOnce() {
        val todo = TodoEntity(
            id = 1, title = "t", strategy = TodoEntity.STRATEGY_TIME_POINT,
            startAt = anchor
        )
        assertEquals(anchor, TodoPolicy.nextFireAt(todo, now = anchor - 1))
        assertNull(TodoPolicy.nextFireAt(todo, now = anchor))
    }

    @Test
    fun intervalRespectsOptionalEndAt() {
        val todo = TodoEntity(
            id = 1, title = "t", strategy = TodoEntity.STRATEGY_INTERVAL,
            startAt = anchor, endAt = anchor + 5 * hour,
            intervalCount = 6, intervalUnit = TodoEntity.UNIT_HOUR
        )
        // 下一个触发点 6h > endAt(5h) → 停
        assertNull(TodoPolicy.nextFireAt(todo, now = anchor + hour))
    }

    @Test
    fun completedOrDisabledNeverFires() {
        val done = TodoEntity(
            id = 1, title = "t", strategy = TodoEntity.STRATEGY_INTERVAL,
            startAt = anchor, intervalCount = 1, intervalUnit = TodoEntity.UNIT_HOUR,
            completedAt = anchor
        )
        assertNull(TodoPolicy.nextFireAt(done, now = anchor + 2 * hour))
        val disabled = done.copy(completedAt = null, enabled = false)
        assertNull(TodoPolicy.nextFireAt(disabled, now = anchor + 2 * hour))
    }

    @Test
    fun windowFiresAtStartOnly() {
        val todo = TodoEntity(
            id = 1, title = "t", strategy = TodoEntity.STRATEGY_WINDOW,
            startAt = anchor, endAt = anchor + 4 * hour
        )
        assertEquals(anchor, TodoPolicy.nextFireAt(todo, now = anchor - 1))
        assertNull(TodoPolicy.nextFireAt(todo, now = anchor))
        assertNull(TodoPolicy.nextFireAt(todo, now = anchor + 3 * hour))
    }

    @Test
    fun windowExpiresAtEnd() {
        val todo = TodoEntity(
            id = 1, title = "t", strategy = TodoEntity.STRATEGY_WINDOW,
            startAt = anchor, endAt = anchor + 4 * hour
        )
        assertFalse(TodoPolicy.windowExpired(todo, anchor + 4 * hour - 1))
        assertTrue(TodoPolicy.windowExpired(todo, anchor + 4 * hour))
        assertFalse(
            TodoPolicy.windowExpired(
                todo.copy(strategy = TodoEntity.STRATEGY_INTERVAL),
                anchor + 10 * hour
            )
        )
    }
}
