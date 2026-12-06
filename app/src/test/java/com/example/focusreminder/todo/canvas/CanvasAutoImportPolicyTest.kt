package com.example.focusreminder.todo.canvas

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Canvas 自动导入判定规则单测（v2.9.15）：夜间窗口边界、失败提醒阈值、隔夜补导判定。
 */
class CanvasAutoImportPolicyTest {

    @Test
    fun `夜间窗口边界_23点起到次日8点前_含8点整为白天`() {
        // 白天
        assertFalse(CanvasAutoImportPolicy.isNight(8))
        assertFalse(CanvasAutoImportPolicy.isNight(12))
        assertFalse(CanvasAutoImportPolicy.isNight(22))
        // 夜间：23:00 起、0:00–7:59
        assertTrue(CanvasAutoImportPolicy.isNight(23))
        assertTrue(CanvasAutoImportPolicy.isNight(0))
        assertTrue(CanvasAutoImportPolicy.isNight(7))
    }

    @Test
    fun `连续失败第3次提醒一次_其余次数不打扰`() {
        assertFalse(CanvasAutoImportPolicy.shouldNotifyFailure(1))
        assertFalse(CanvasAutoImportPolicy.shouldNotifyFailure(2))
        assertTrue(CanvasAutoImportPolicy.shouldNotifyFailure(3))
        // 之后不重复轰炸，直到成功清零后重新累计
        assertFalse(CanvasAutoImportPolicy.shouldNotifyFailure(4))
        assertFalse(CanvasAutoImportPolicy.shouldNotifyFailure(10))
    }

    @Test
    fun `补导判定_从未成功或距上次成功满2小时`() {
        val now = 1_000_000_000_000L
        assertTrue(CanvasAutoImportPolicy.catchUpNeeded(0L, now)) // 从未自动导入过
        assertTrue(CanvasAutoImportPolicy.catchUpNeeded(now - 2 * 60 * 60 * 1000L, now))
        assertFalse(CanvasAutoImportPolicy.catchUpNeeded(now - 119 * 60 * 1000L, now))
    }
}
