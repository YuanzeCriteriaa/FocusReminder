package com.example.focusreminder

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleJsonTest {

    @Test
    fun roundTripPreservesFieldsAndNullButtons() {
        val rule = Rule(
            id = 42L,
            packageName = "com.example.target",
            appLabel = "目标",
            thresholdMillis = 90_000L,
            message = "休息一下",
            repeatIntervalMillis = 120_000L,
            ackText = null,
            closeText = null,
            shortLeaveGraceMillis = 600_000L,
            notificationId = 7,
            enabled = false,
            createdAt = 1000L,
            updatedAt = 2000L,
            syncId = "sync-1"
        )

        val json = rule.toJson()
        val restored = Rule.fromJson(json)

        assertEquals(rule, restored)
        assertNull(restored.ackText)
        assertNull(restored.closeText)
        assertFalse(restored.enabled)
    }

    @Test
    fun oldJsonWithoutNewFieldsUsesDefaults() {
        val old = JSONObject().apply {
            put("id", 1L)
            put("packageName", "com.example.old")
            put("appLabel", "旧应用")
            put("thresholdMillis", 20_000L)
            put("message", "")
        }

        val rule = Rule.fromJson(old)

        assertEquals("旧应用", rule.appLabel)
        assertTrue(rule.enabled)
        assertEquals(0, rule.notificationId)
        assertEquals("", rule.syncId)
        assertEquals("我知道了", rule.ackText)
        assertEquals("那我走？", rule.closeText)
        assertTrue(rule.notificationSticky)
        assertEquals(10, rule.swipeSnoozeMinutes)
    }

    @Test
    fun notificationDismissModeRoundTrips() {
        val rule = Rule(
            id = 7L,
            packageName = "com.example.target",
            appLabel = "目标",
            thresholdMillis = 20_000L,
            message = "",
            notificationId = 8,
            notificationSticky = false,
            swipeSnoozeMinutes = 30,
            createdAt = 1L,
            updatedAt = 2L,
            syncId = "s"
        )
        val restored = Rule.fromJson(rule.toJson())
        assertFalse(restored.notificationSticky)
        assertEquals(30, restored.swipeSnoozeMinutes)
        assertEquals(rule, restored)
    }
}
