package com.example.focusreminder.focus.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusOverlayPolicyTest {

    @Test
    fun graceLadderFollowsViolationCount() {
        assertEquals(10, FocusOverlayPolicy.graceSeconds(0))
        assertEquals(5, FocusOverlayPolicy.graceSeconds(1))
        assertEquals(0, FocusOverlayPolicy.graceSeconds(2))
        assertEquals(0, FocusOverlayPolicy.graceSeconds(5))
        assertEquals(0, FocusOverlayPolicy.graceSeconds(100))
    }

    @Test
    fun negativeViolationsTreatedAsNone() {
        assertEquals(10, FocusOverlayPolicy.graceSeconds(-1))
    }

    @Test
    fun quickReturnWindowIsFiveMinutes() {
        assertEquals(5 * 60_000L, FocusOverlayPolicy.QUICK_RETURN_WINDOW_MILLIS)
    }
}
