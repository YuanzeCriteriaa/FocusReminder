package com.example.focusreminder.settings.acceptance

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验收助手纯逻辑：AUTO 检查器分发、smoke 合并、版本比较、Markdown 报告格式化。 */
class AcceptanceStateCheckerTest {

    private fun state(
        dbOpenOk: Boolean = true,
        dbVersion: Int? = 17,
        workers: List<AcceptanceStateChecker.WorkerStatus> = listOf(
            AcceptanceStateChecker.WorkerStatus("canvas_auto_import", "ENQUEUED"),
            AcceptanceStateChecker.WorkerStatus("daily_bookkeeping_summary", "ENQUEUED"),
        ),
        strongEnabledCount: Int = 2,
        nextStrong: Long? = 1_000_000L,
    ) = AcceptanceStateChecker.AcceptanceState(
        versionName = "2.9.16",
        versionCode = 42,
        dbOpenOk = dbOpenOk,
        dbVersion = dbVersion,
        permissions = AcceptanceStateChecker.PermissionSnapshot(
            exactAlarm = true, accessibility = true, postNotification = true,
            listenerEnabled = true, batteryIgnored = false,
        ),
        channels = AcceptanceStateChecker.channelExpectations.map { (id, label) ->
            AcceptanceStateChecker.ChannelStatus(id, label, exists = true)
        },
        workers = workers,
        nextReminders = listOf(
            AcceptanceStateChecker.NextReminderLine("定时提醒", "起床", 2_000_000L)
        ),
        strongEnabledCount = strongEnabledCount,
        nextStrongTriggerAt = nextStrong,
        daoCounts = listOf("流水" to 3),
    )

    // ===== AUTO 检查器 =====

    @Test
    fun `db 检查-版本正确则通过`() {
        val r = AcceptanceStateChecker.runAutoCheck(AcceptanceConfig.CHECK_DB, state())
        assertEquals(AcceptanceStateChecker.AutoResult.PASS, r.result)
    }

    @Test
    fun `db 检查-版本不符则失败`() {
        val r = AcceptanceStateChecker.runAutoCheck(AcceptanceConfig.CHECK_DB, state(dbVersion = 16))
        assertEquals(AcceptanceStateChecker.AutoResult.FAIL, r.result)
    }

    @Test
    fun `db 检查-打不开则失败`() {
        val r = AcceptanceStateChecker.runAutoCheck(
            AcceptanceConfig.CHECK_DB, state(dbOpenOk = false, dbVersion = null)
        )
        assertEquals(AcceptanceStateChecker.AutoResult.FAIL, r.result)
    }

    @Test
    fun `workers 检查-全部注册则通过`() {
        val r = AcceptanceStateChecker.runAutoCheck(AcceptanceConfig.CHECK_WORKERS, state())
        assertEquals(AcceptanceStateChecker.AutoResult.PASS, r.result)
    }

    @Test
    fun `workers 检查-未注册则失败`() {
        val r = AcceptanceStateChecker.runAutoCheck(
            AcceptanceConfig.CHECK_WORKERS,
            state(workers = listOf(AcceptanceStateChecker.WorkerStatus("canvas_auto_import", null)))
        )
        assertEquals(AcceptanceStateChecker.AutoResult.FAIL, r.result)
    }

    @Test
    fun `强提醒检查-未启用视为通过`() {
        val r = AcceptanceStateChecker.runAutoCheck(
            AcceptanceConfig.CHECK_NEXT_STRONG, state(strongEnabledCount = 0, nextStrong = null)
        )
        assertEquals(AcceptanceStateChecker.AutoResult.PASS, r.result)
    }

    @Test
    fun `强提醒检查-有启用无触发点则失败`() {
        val r = AcceptanceStateChecker.runAutoCheck(
            AcceptanceConfig.CHECK_NEXT_STRONG, state(strongEnabledCount = 3, nextStrong = null)
        )
        assertEquals(AcceptanceStateChecker.AutoResult.FAIL, r.result)
    }

    @Test
    fun `未知检查器返回 UNKNOWN`() {
        val r = AcceptanceStateChecker.runAutoCheck("nope", state())
        assertEquals(AcceptanceStateChecker.AutoResult.UNKNOWN, r.result)
    }

    @Test
    fun `渠道期望表 16 项且 id 唯一`() {
        assertEquals(16, AcceptanceStateChecker.channelExpectations.size)
        val ids = AcceptanceStateChecker.channelExpectations.map { it.first }
        assertEquals(ids.size, ids.toSet().size)
    }

    // ===== smoke 合并与版本比较 =====

    @Test
    fun `smoke 合并-通过项计数正确`() {
        val report = AcceptanceStateChecker.mergeSmokeResults(
            listOf("数据库" to null, "任务" to "未注册：x", "强提醒" to null),
            now = 1_000L,
        )
        assertFalse(report.passed)
        assertEquals(2, report.passCount)
        assertEquals(listOf("任务：未注册：x"), report.failures)
    }

    @Test
    fun `smoke 合并-全过则 PASS`() {
        val report = AcceptanceStateChecker.mergeSmokeResults(
            listOf("a" to null, "b" to null), now = 1_000L,
        )
        assertTrue(report.passed)
        assertEquals("PASS（2 项）", report.summaryLine())
    }

    @Test
    fun `版本比较-不同即需自检`() {
        assertTrue(AcceptanceStateChecker.needsSelfCheck(0L, 42L))
        assertTrue(AcceptanceStateChecker.needsSelfCheck(41L, 42L))
        assertFalse(AcceptanceStateChecker.needsSelfCheck(42L, 42L))
    }

    // ===== Markdown 报告 =====

    @Test
    fun `报告包含关键段落与勾选状态`() {
        val report = AcceptanceStateChecker.buildReport(
            state = state(),
            smoke = AcceptancePrefs.SmokeReport(at = 1_000L, passCount = 4, failures = emptyList()),
            checkedByCode = mapOf(41L to setOf("v41_note_tap")),
            triggerResults = mapOf("test_notification" to "测试通知已发送 · 12-07 10:00"),
            now = 1_000_000L,
            zone = ZoneId.of("Asia/Shanghai"),
        )
        assertTrue(report.contains("# 时账验收报告"))
        assertTrue(report.contains("## 更新自检"))
        assertTrue(report.contains("PASS（4 项）"))
        assertTrue(report.contains("## 状态核查"))
        assertTrue(report.contains("电池优化豁免：❌"))
        assertTrue(report.contains("渠道（已创建 16/16）"))
        assertTrue(report.contains("[x] ③ 结果通知点击进日历页，划掉后不弹回"))
        assertTrue(report.contains("[ ] ⑤ 飞行模式连跑 3 轮"))
        assertTrue(report.contains("进度 1/5"))
        assertTrue(report.contains("测试通知已发送"))
        assertTrue(report.contains("2.9.16 (42)"))
    }

    @Test
    fun `报告-自检异常逐条标出`() {
        val report = AcceptanceStateChecker.buildReport(
            state = state(dbOpenOk = false, dbVersion = null),
            smoke = AcceptancePrefs.SmokeReport(1_000L, 3, listOf("数据库：打不开")),
            checkedByCode = emptyMap(),
            triggerResults = emptyMap(),
            now = 1_000_000L,
            zone = ZoneId.of("Asia/Shanghai"),
        )
        assertTrue(report.contains("❌ 数据库：打不开"))
        assertTrue(report.contains("异常 1 项"))
        assertTrue(report.contains("数据库：打不开 ❌"))
    }
}
