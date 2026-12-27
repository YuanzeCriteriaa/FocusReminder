package com.example.focusreminder.settings.acceptance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验收助手配置结构合法性：id 唯一、版本递增、AUTO 项必须绑定检查器。 */
class AcceptanceConfigTest {

    @Test
    fun `清单条目 id 全局唯一`() {
        val ids = AcceptanceConfig.checklists.flatMap { it.items }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `versionCode 严格递增且不重复`() {
        val codes = AcceptanceConfig.checklists.map { it.versionCode }
        assertEquals(codes.size, codes.toSet().size)
        assertEquals(codes.sorted(), codes)
    }

    @Test
    fun `AUTO 项必须带检查器 id 且 MANUAL 项不带`() {
        AcceptanceConfig.checklists.flatMap { it.items }.forEach { item ->
            if (item.kind == CheckKind.AUTO) {
                assertNotNull("AUTO 项缺 autoCheckerId：${item.id}", item.autoCheckerId)
            } else {
                assertNull("MANUAL 项不应带 autoCheckerId：${item.id}", item.autoCheckerId)
            }
        }
    }

    @Test
    fun `AUTO 项的检查器 id 都在已知常量内`() {
        val known = setOf(
            AcceptanceConfig.CHECK_DB,
            AcceptanceConfig.CHECK_WORKERS,
            AcceptanceConfig.CHECK_NEXT_STRONG,
        )
        AcceptanceConfig.checklists.flatMap { it.items }
            .filter { it.kind == CheckKind.AUTO }
            .forEach { assertTrue("未知检查器：${it.autoCheckerId}", it.autoCheckerId in known) }
    }

    @Test
    fun `触发器 id 各版本内唯一且非空`() {
        // 同一触发器可出现在多个版本节（复用设计），但单节内不得重复
        AcceptanceConfig.checklists.forEach { checklist ->
            val ids = checklist.triggers.map { it.id }
            assertEquals("版本 ${checklist.versionCode} 触发器 id 重复", ids.size, ids.toSet().size)
            ids.forEach { assertTrue(it.isNotBlank()) }
        }
    }

    @Test
    fun `当前版本为清单最后一节`() {
        assertEquals(AcceptanceConfig.checklists.last(), AcceptanceConfig.current)
        assertEquals(69L, AcceptanceConfig.current.versionCode)
    }

    @Test
    fun `按 versionCode 可查清单且查不到返回 null`() {
        assertEquals(41L, AcceptanceConfig.byVersionCode(41)?.versionCode)
        assertEquals(42L, AcceptanceConfig.byVersionCode(42)?.versionCode)
        assertEquals(43L, AcceptanceConfig.byVersionCode(43)?.versionCode)
        assertEquals(44L, AcceptanceConfig.byVersionCode(44)?.versionCode)
        assertEquals(45L, AcceptanceConfig.byVersionCode(45)?.versionCode)
        assertEquals(46L, AcceptanceConfig.byVersionCode(46)?.versionCode)
        assertEquals(47L, AcceptanceConfig.byVersionCode(47)?.versionCode)
        assertEquals(49L, AcceptanceConfig.byVersionCode(49)?.versionCode)
        assertEquals(50L, AcceptanceConfig.byVersionCode(50)?.versionCode)
        assertEquals(51L, AcceptanceConfig.byVersionCode(51)?.versionCode)
        assertEquals(52L, AcceptanceConfig.byVersionCode(52)?.versionCode)
        assertEquals(53L, AcceptanceConfig.byVersionCode(53)?.versionCode)
        assertEquals(54L, AcceptanceConfig.byVersionCode(54)?.versionCode)
        assertEquals(55L, AcceptanceConfig.byVersionCode(55)?.versionCode)
        assertEquals(56L, AcceptanceConfig.byVersionCode(56)?.versionCode)
        assertEquals(57L, AcceptanceConfig.byVersionCode(57)?.versionCode)
        assertEquals(58L, AcceptanceConfig.byVersionCode(58)?.versionCode)
        assertEquals(59L, AcceptanceConfig.byVersionCode(59)?.versionCode)
        assertEquals(60L, AcceptanceConfig.byVersionCode(60)?.versionCode)
        assertEquals(61L, AcceptanceConfig.byVersionCode(61)?.versionCode)
        assertEquals(62L, AcceptanceConfig.byVersionCode(62)?.versionCode)
        assertEquals(63L, AcceptanceConfig.byVersionCode(63)?.versionCode)
        assertEquals(64L, AcceptanceConfig.byVersionCode(64)?.versionCode)
        assertEquals(65L, AcceptanceConfig.byVersionCode(65)?.versionCode)
        assertEquals(66L, AcceptanceConfig.byVersionCode(66)?.versionCode)
        assertEquals(67L, AcceptanceConfig.byVersionCode(67)?.versionCode)
        assertEquals(68L, AcceptanceConfig.byVersionCode(68)?.versionCode)
        assertEquals(69L, AcceptanceConfig.byVersionCode(69)?.versionCode)
        assertNull(AcceptanceConfig.byVersionCode(999))
    }

    @Test
    fun `一键验收安全触发器不含强提醒试弹与 TTS`() {
        val safe = AcceptanceConfig.oneClickTriggerIds.toSet()
        assertTrue(AcceptanceConfig.TRIGGER_STRONG_DEMO !in safe)
        assertTrue(AcceptanceConfig.TRIGGER_STRONG_TTS !in safe)
        assertEquals(6, safe.size)
    }
}
