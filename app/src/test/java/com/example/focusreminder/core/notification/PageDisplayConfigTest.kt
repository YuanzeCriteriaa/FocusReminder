package com.example.focusreminder.core.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面三态纯逻辑（v2.9.21）：prefs I/O 依赖 Context 不进单测，
 * 这里只锁 Config 的判定语义——HIDDEN 只抽底栏、MUTED 才停打扰。
 */
class PageDisplayConfigTest {

    @Test
    fun defaultAllNormal() {
        val config = PageDisplayConfig.Config()
        for (page in PageDisplayConfig.Page.entries) {
            assertTrue(config.stateOf(page) == PageDisplayConfig.State.NORMAL)
            assertFalse(config.isHidden(page))
            assertFalse(config.isDisturbancePaused(page))
        }
    }

    @Test
    fun hiddenOnlyRemovesTabKeepsDisturbance() {
        val config = PageDisplayConfig.Config(
            states = mapOf(PageDisplayConfig.Page.CALENDAR to PageDisplayConfig.State.HIDDEN)
        )
        assertTrue(config.isHidden(PageDisplayConfig.Page.CALENDAR))
        assertFalse(config.isDisturbancePaused(PageDisplayConfig.Page.CALENDAR))
        // 其余页不受牵连
        assertFalse(config.isHidden(PageDisplayConfig.Page.MONITOR))
        assertFalse(config.isDisturbancePaused(PageDisplayConfig.Page.BOOKKEEPING))
    }

    @Test
    fun mutedPausesDisturbanceAndHidesTab() {
        val config = PageDisplayConfig.Config(
            states = mapOf(
                PageDisplayConfig.Page.MONITOR to PageDisplayConfig.State.MUTED,
                PageDisplayConfig.Page.BOOKKEEPING to PageDisplayConfig.State.MUTED
            )
        )
        for (page in listOf(
            PageDisplayConfig.Page.MONITOR,
            PageDisplayConfig.Page.BOOKKEEPING
        )) {
            assertTrue(config.isHidden(page))
            assertTrue(config.isDisturbancePaused(page))
        }
        // 日历/统计独立
        assertFalse(config.isDisturbancePaused(PageDisplayConfig.Page.CALENDAR))
        assertFalse(config.isHidden(PageDisplayConfig.Page.STATS))
    }

    @Test
    fun perPageIndependent() {
        val config = PageDisplayConfig.Config(
            states = mapOf(
                PageDisplayConfig.Page.MONITOR to PageDisplayConfig.State.HIDDEN,
                PageDisplayConfig.Page.CALENDAR to PageDisplayConfig.State.MUTED
            )
        )
        assertTrue(config.stateOf(PageDisplayConfig.Page.MONITOR) == PageDisplayConfig.State.HIDDEN)
        assertTrue(config.stateOf(PageDisplayConfig.Page.CALENDAR) == PageDisplayConfig.State.MUTED)
        assertTrue(config.stateOf(PageDisplayConfig.Page.STATS) == PageDisplayConfig.State.NORMAL)
    }
}
