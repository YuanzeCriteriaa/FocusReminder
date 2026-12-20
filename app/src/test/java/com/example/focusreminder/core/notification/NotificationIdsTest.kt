package com.example.focusreminder.core.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIdsTest {

    @Test
    fun rangesDoNotOverlap() {
        assertTrue(NotificationIds.FOCUS_RULE_START <= NotificationIds.FOCUS_RULE_END)
        assertTrue(NotificationIds.FOCUS_RULE_END < NotificationIds.CALENDAR_START)
        assertTrue(NotificationIds.CALENDAR_END < NotificationIds.BOOKKEEPING_START)
        assertTrue(NotificationIds.BOOKKEEPING_END < NotificationIds.HEALTH)
        assertTrue(NotificationIds.HEALTH < NotificationIds.DAILY_SUMMARY)
        assertTrue(NotificationIds.DAILY_SUMMARY < NotificationIds.BOOK_DRAFT)
    }

    @Test
    fun strongReminderCoversReminderRangesAndHealth() {
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.FOCUS_RULE_START))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.FOCUS_RULE_END))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.CALENDAR_START))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.CALENDAR_END))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.REMINDER_START))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.REMINDER_END))
        assertTrue(NotificationIds.isStrongReminderId(NotificationIds.HEALTH))
    }

    @Test
    fun strongReminderExcludesInfoNotificationsAndBookkeeping() {
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.BOOKKEEPING_START))
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.BOOKKEEPING_END))
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.DAILY_SUMMARY))
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.BOOK_DRAFT))
        assertFalse(NotificationIds.isStrongReminderId(0))
        assertFalse(NotificationIds.isStrongReminderId(-1))
    }

    @Test
    fun windowTodoNotificationSurvivesEnterAppCleanup() {
        val windowId = NotificationIds.todoNotificationId(
            todoId = 1,
            strong = true,
            window = true
        )
        assertTrue(windowId in NotificationIds.TODO_WINDOW_START..NotificationIds.TODO_WINDOW_END)
        assertFalse(NotificationIds.isStrongReminderId(windowId))
        assertFalse(
            NotificationIds.isStrongReminderId(
                NotificationIds.todoNotificationId(todoId = 1, strong = false, window = true)
            )
        )
    }

    @Test
    fun todoIdRangesAreSeparated() {
        val strong = NotificationIds.todoNotificationId(todoId = 7, strong = true)
        val normal = NotificationIds.todoNotificationId(todoId = 7, strong = false)
        val window = NotificationIds.todoNotificationId(todoId = 7, strong = true, window = true)
        assertTrue(strong in NotificationIds.TODO_STRONG_START..NotificationIds.TODO_STRONG_END)
        assertTrue(normal in NotificationIds.TODO_NORMAL_START..NotificationIds.TODO_NORMAL_END)
        assertTrue(window in NotificationIds.TODO_WINDOW_START..NotificationIds.TODO_WINDOW_END)
        assertTrue(strong != normal && normal != window && strong != window)
    }

    @Test
    fun focusTimerIdsAreSeparatedAndNotStrong() {
        assertTrue(NotificationIds.TIMETABLE_FOCUS < NotificationIds.FOCUS_TIMER_ONGOING)
        assertTrue(NotificationIds.FOCUS_TIMER_ONGOING < NotificationIds.FOCUS_TIMER_DONE)
        assertTrue(NotificationIds.FOCUS_TIMER_DONE < NotificationIds.FOCUS_TIMER_LEAVE_ALERT)
        assertTrue(NotificationIds.FOCUS_TIMER_LEAVE_ALERT < NotificationIds.TODO_NORMAL_START)
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.FOCUS_TIMER_ONGOING))
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.FOCUS_TIMER_DONE))
        assertFalse(NotificationIds.isStrongReminderId(NotificationIds.FOCUS_TIMER_LEAVE_ALERT))
    }
}
