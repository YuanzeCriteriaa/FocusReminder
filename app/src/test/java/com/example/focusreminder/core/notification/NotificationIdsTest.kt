package com.example.focusreminder.core.notification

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
}
