package com.example.focusreminder.core.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 类别级通知总开关（v2.11.0「通知规则收编」）纯逻辑：prefs I/O 依赖 Context 不进单测，
 * 这里锁默认语义——五类开关默认全开（不改变既有行为），互拷贝互不牵连。
 */
class NotificationRulesTest {

    @Test
    fun `默认五类全开`() {
        val state = NotificationRules.State()
        assertTrue(state.calendarReminder)
        assertTrue(state.reminderAlert)
        assertTrue(state.taskDue)
        assertTrue(state.todo)
        assertTrue(state.assignmentDue)
    }

    @Test
    fun `关掉一类不影响其余`() {
        val state = NotificationRules.State().copy(todo = false)
        assertFalse(state.todo)
        assertTrue(state.calendarReminder)
        assertTrue(state.reminderAlert)
        assertTrue(state.taskDue)
        assertTrue(state.assignmentDue)
    }
}
