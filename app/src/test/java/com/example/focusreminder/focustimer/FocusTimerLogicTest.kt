package com.example.focusreminder.focustimer

import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.focustimer.data.AppMonitorMode
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.data.FocusTimerConfig
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.FocusTimerRuntimeState
import com.example.focusreminder.focustimer.data.PauseKind
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerPhase
import com.example.focusreminder.focustimer.data.TimerStatus
import com.example.focusreminder.focustimer.data.TimerTrack
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 专注计时器纯逻辑单元测试（v2.15.0）。 */
class FocusTimerLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun epoch(date: LocalDate, hour: Int = 10, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `默认配置与边界裁剪正确`() {
        val def = FocusTimerConfig()
        assertEquals(5, def.scoutMinutes)
        assertTrue(def.isChainReadyConfirmEnabled)
        assertFalse(def.freeReadyConfirmEnabled)
        assertEquals(3, def.singlePauseLimitMinutes)
        assertEquals(15, def.roundPauseLimitMinutes)
        assertEquals(15, def.reservationMinutes)
        assertEquals(25, def.focusMinutes)
        assertEquals(5, def.shortBreakMinutes)
        assertEquals(15, def.longBreakMinutes)
        assertEquals(4, def.roundsBeforeLongBreak)

        // 整轮上限不得低于单次上限
        val eff = FocusTimerConfig(singlePauseLimitMinutes = 20, roundPauseLimitMinutes = 5).effective()
        assertEquals(20, eff.singlePauseLimitMinutes)
        assertEquals(20, eff.roundPauseLimitMinutes)
    }

    @Test
    fun `打卡项 ID 列表编解码去重排序`() {
        assertNull(FocusTimerLogic.encodeGoalIds(emptyList()))
        assertEquals("[1,3,5]", FocusTimerLogic.encodeGoalIds(listOf(5L, 1L, 3L, 1L)))
        assertEquals(listOf(1L, 3L, 5L), FocusTimerLogic.parseGoalIds("[1, 3, 5, 3]"))
        assertEquals(emptyList<Long>(), FocusTimerLogic.parseGoalIds(null))
        assertEquals(emptyList<Long>(), FocusTimerLogic.parseGoalIds("[]"))
    }

    @Test
    fun `轮次展示计算-运行中与休息中均准确`() {
        // 第 1 轮空闲与运行中
        assertEquals(1, FocusTimerLogic.displayRoundInCycle(TimerStatus.IDLE, TimerPhase.FOCUS, 0, null, 4))
        assertEquals(1, FocusTimerLogic.displayRoundInCycle(TimerStatus.RUNNING, TimerPhase.FOCUS, 0, null, 4))
        // 第 1 轮刚结束待短休 / 短休中
        assertEquals(1, FocusTimerLogic.displayRoundInCycle(TimerStatus.IDLE, TimerPhase.FOCUS, 1, TimerPhase.SHORT_BREAK, 4))
        assertEquals(1, FocusTimerLogic.displayRoundInCycle(TimerStatus.RUNNING, TimerPhase.SHORT_BREAK, 1, null, 4))
        // 第 2 轮运行中
        assertEquals(2, FocusTimerLogic.displayRoundInCycle(TimerStatus.RUNNING, TimerPhase.FOCUS, 1, null, 4))
        // 第 4 轮刚结束待长休 / 长休中
        assertEquals(4, FocusTimerLogic.displayRoundInCycle(TimerStatus.IDLE, TimerPhase.FOCUS, 4, TimerPhase.LONG_BREAK, 4))
        assertEquals(4, FocusTimerLogic.displayRoundInCycle(TimerStatus.RUNNING, TimerPhase.LONG_BREAK, 4, null, 4))
    }

    @Test
    fun `提前结束阈值-满1分钟记完成不足丢弃`() {
        assertNull(FocusTimerLogic.classifyEarlyFinish(0L))
        assertNull(FocusTimerLogic.classifyEarlyFinish(59_999L))
        assertEquals(
            FocusTimerSessionEntity.STATUS_COMPLETED,
            FocusTimerLogic.classifyEarlyFinish(60_000L)
        )
    }

    @Test
    fun `专注链暂停超时受单次与整轮双上限约束`() {
        val cfg = FocusTimerConfig(singlePauseLimitMinutes = 3, roundPauseLimitMinutes = 15)
        val pausedAt = 1_000_000L

        // 整轮剩余 15 分，受单次 3 分限制（需开启严格纪律）
        val s1 = FocusTimerRuntimeState(
            status = TimerStatus.PAUSED,
            track = TimerTrack.CHAIN,
            phase = TimerPhase.FOCUS,
            strictDiscipline = true,
            pausedAtMillis = pausedAt,
            pauseKind = PauseKind.AUTO,
            totalPausedMillisInRound = 0L
        )
        assertEquals(pausedAt + 3 * 60_000L, FocusTimerLogic.pauseTimeoutAtMillis(s1, cfg))
        assertFalse(FocusTimerLogic.isRoundPauseLimitExceeded(s1, cfg, pausedAt + 3 * 60_000L))

        // 默认关闭严格纪律时不设暂停超时
        assertNull(FocusTimerLogic.pauseTimeoutAtMillis(s1.copy(strictDiscipline = false), cfg))

        // 整轮已暂停 14 分，仅剩 1 分，受整轮上限限制
        val s2 = s1.copy(totalPausedMillisInRound = 14 * 60_000L)
        assertEquals(pausedAt + 60_000L, FocusTimerLogic.pauseTimeoutAtMillis(s2, cfg))
        assertTrue(FocusTimerLogic.isRoundPauseLimitExceeded(s2, cfg, pausedAt + 60_000L))

        // 自由计时与休息期不设暂停超时
        assertNull(FocusTimerLogic.pauseTimeoutAtMillis(s1.copy(track = TimerTrack.FREE), cfg))
        assertNull(FocusTimerLogic.pauseTimeoutAtMillis(s1.copy(phase = TimerPhase.SHORT_BREAK), cfg))
    }

    @Test
    fun `下一次精确闹钟取倒计时与15秒切出宽限的较早值`() {
        val cfg = FocusTimerConfig()
        val running = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            segmentStartedAtMillis = 10_000L,
            targetDurationMillis = 100_000L,
            leaveStartedAtMillis = 20_000L
        )
        assertEquals(35_000L, FocusTimerLogic.nextAlarmAtMillis(running, cfg))

        val noLeave = running.copy(leaveStartedAtMillis = 0L)
        assertEquals(110_000L, FocusTimerLogic.nextAlarmAtMillis(noLeave, cfg))

        val reserving = FocusTimerRuntimeState(
            status = TimerStatus.RESERVING,
            reservationEndAtMillis = 900_000L
        )
        assertEquals(900_000L, FocusTimerLogic.nextAlarmAtMillis(reserving, cfg))
    }

    @Test
    fun `前台应用允许判定-息屏本应用桌面放行及双模切换`() {
        val self = "com.example.focusreminder"
        val launchers = setOf("com.android.launcher")
        val white = setOf("com.dict.app")
        val black = setOf("com.bilibili.app")

        // 息屏/锁屏一律放行
        assertTrue(
            FocusTimerLogic.isForegroundAllowed(
                "com.bilibili.app", self, launchers, true, AppMonitorMode.WHITELIST, emptySet(), black
            )
        )
        // 本应用、桌面、null 放行
        assertTrue(FocusTimerLogic.isForegroundAllowed(self, self, launchers, false, AppMonitorMode.WHITELIST, emptySet(), black))
        assertTrue(FocusTimerLogic.isForegroundAllowed("com.android.launcher", self, launchers, false, AppMonitorMode.WHITELIST, emptySet(), black))
        assertTrue(FocusTimerLogic.isForegroundAllowed(null, self, launchers, false, AppMonitorMode.WHITELIST, emptySet(), black))

        // 白名单模式
        assertTrue(FocusTimerLogic.isForegroundAllowed("com.dict.app", self, launchers, false, AppMonitorMode.WHITELIST, white, black))
        assertFalse(FocusTimerLogic.isForegroundAllowed("com.other.app", self, launchers, false, AppMonitorMode.WHITELIST, white, black))

        // 黑名单模式
        assertFalse(FocusTimerLogic.isForegroundAllowed("com.bilibili.app", self, launchers, false, AppMonitorMode.BLACKLIST, white, black))
        assertTrue(FocusTimerLogic.isForegroundAllowed("com.other.app", self, launchers, false, AppMonitorMode.BLACKLIST, white, black))
    }

    @Test
    fun `到期结算-正常完成与超期5分钟宽限不自动连贯`() {
        val cfg = FocusTimerConfig(focusMinutes = 25, shortBreakMinutes = 5, breakEnabled = true, autoContinue = true)
        val start = 1_000_000L
        val end = start + 25 * 60_000L
        val state = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = TimerTrack.CHAIN,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            chainId = 1L,
            startedAtMillis = start,
            segmentStartedAtMillis = start,
            targetDurationMillis = 25 * 60_000L,
            completedFocusRounds = 0,
            linkedType = FocusTimerSessionEntity.LINK_TODO,
            linkedId = 9L,
            linkedTitle = "背单词"
        )

        assertNull(FocusTimerLogic.settleIfExpired(state, cfg, end - 1L))

        val onTime = FocusTimerLogic.settleIfExpired(state, cfg, end + 1_000L, nextChainIndex = 7)
        assertNotNull(onTime)
        assertEquals(TimerPhase.FOCUS, onTime!!.finishedPhase)
        assertEquals(TimerPhase.SHORT_BREAK, onTime.autoStartedNextPhase)
        assertEquals(TimerStatus.RUNNING, onTime.nextState.status)
        assertEquals(7, onTime.completedFocusSession?.chainIndex)
        assertEquals("背单词", onTime.checkInPrompt?.linkedTitle)

        // 超期超过 5 分钟（如关机）不再自动连贯
        val overdue = FocusTimerLogic.settleIfExpired(state, cfg, end + 6 * 60_000L, nextChainIndex = 7)
        assertNotNull(overdue)
        assertNull(overdue!!.autoStartedNextPhase)
        assertEquals(TimerStatus.IDLE, overdue.nextState.status)
        assertEquals(TimerPhase.SHORT_BREAK, overdue.nextState.pendingBreakPhase)
    }

    @Test
    fun `每日打卡进度与多打卡去重统计及跨月1号昨日对比`() {
        val g1 = FocusCheckinGoalEntity(id = 1L, name = "学习", dailyTargetMinutes = 15)
        val g2 = FocusCheckinGoalEntity(id = 2L, name = "科研", dailyTargetMinutes = 30)
        val today = LocalDate.of(2026, 12, 1) // 每月 1 号，周二
        val yesterday = today.minusDays(1)    // 2026-11-30，周一
        val dayBefore = today.minusDays(2)    // 2026-11-29

        val sessions = listOf(
            // 昨天 30 分钟同时计入 g1 和 g2
            FocusTimerSessionEntity(
                id = 1L, mode = FocusTimerSessionEntity.MODE_POMODORO,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = "高数", checkinGoalIdsJson = "[1,2]",
                actualDurationMillis = 30 * 60_000L,
                startedAt = epoch(yesterday, 20, 0), endedAt = epoch(yesterday, 20, 30)
            ),
            // 前天 20 分钟仅计入 g1
            FocusTimerSessionEntity(
                id = 2L, mode = FocusTimerSessionEntity.MODE_POMODORO,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = "英语", checkinGoalIdsJson = "[1]",
                actualDurationMillis = 20 * 60_000L,
                startedAt = epoch(dayBefore, 9, 0), endedAt = epoch(dayBefore, 9, 20)
            ),
            // 今天一条 10 分钟已完成（未达 g1 的 15 分门槛）
            FocusTimerSessionEntity(
                id = 3L, mode = FocusTimerSessionEntity.MODE_STOPWATCH,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = "高数", checkinGoalIdsJson = "[1]",
                actualDurationMillis = 10 * 60_000L,
                startedAt = epoch(today, 10, 0), endedAt = epoch(today, 10, 10)
            ),
            // 今天一条已放弃记录，不计入统计与打卡
            FocusTimerSessionEntity(
                id = 4L, mode = FocusTimerSessionEntity.MODE_POMODORO,
                status = FocusTimerSessionEntity.STATUS_ABANDONED,
                label = "高数", checkinGoalIdsJson = "[1,2]",
                actualDurationMillis = 20 * 60_000L,
                startedAt = epoch(today, 11, 0), endedAt = epoch(today, 11, 20)
            )
        )

        val progress = FocusTimerLogic.computeCheckinProgress(listOf(g1, g2), sessions, today, zone)
        // g1: 前天+昨天达标，今天未达标 -> 仍保留连胜 2 天（半亮火焰）
        assertEquals(2, progress[0].streakDays)
        assertFalse(progress[0].todayCompleted)
        assertEquals(10 * 60_000L, progress[0].todayMillis)
        assertTrue(progress[0].weekDaysCompleted[0]) // 周一 11-30 达标
        assertFalse(progress[0].weekDaysCompleted[1]) // 周二 12-01 未达标

        // g2: 昨天达标 -> 连胜 1 天
        assertEquals(1, progress[1].streakDays)
        assertFalse(progress[1].todayCompleted)

        // 统计「本月」（12-01..12-01），但传入含 11-30 的记录 -> 昨日对比不丢失，且 11-30 多打卡不重复算
        val stats = FocusTimerLogic.aggregateStats(sessions, today, today, today, zone)
        assertEquals(10 * 60_000L, stats.totalMillis)
        assertEquals(1, stats.completedCount)
        assertEquals(10 * 60_000L, stats.todayMillis)
        assertEquals(30 * 60_000L, stats.yesterdayMillis)
        assertEquals(3, stats.currentStreakDays)
    }

    @Test
    fun `分格进度条按每5分钟一格且受3到12格上下限约束`() {
        // 15 分钟 -> 3 格，已完成 12 分钟 -> 1.0, 1.0, 0.4
        val s15 = FocusTimerLogic.computeSegmentedProgress(12 * 60_000L, 15 * 60_000L)
        assertEquals(3, s15.size)
        assertEquals(1f, s15[0], 0.001f)
        assertEquals(1f, s15[1], 0.001f)
        assertEquals(0.4f, s15[2], 0.001f)

        // 30 分钟 -> 6 格
        assertEquals(6, FocusTimerLogic.computeSegmentedProgress(0L, 30 * 60_000L).size)
        // 10 分钟 -> 下限 3 格
        assertEquals(3, FocusTimerLogic.computeSegmentedProgress(0L, 10 * 60_000L).size)
        // 120 分钟 -> 上限 12 格
        assertEquals(12, FocusTimerLogic.computeSegmentedProgress(60 * 60_000L, 120 * 60_000L).size)
    }

    @Test
    fun `切科提示-连续同主题触发且忽略未分类`() {
        val now = 10_000_000L
        val sessions = listOf(
            FocusTimerSessionEntity(
                id = 1L, mode = FocusTimerSessionEntity.MODE_POMODORO,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = "高数", actualDurationMillis = 25 * 60_000L,
                startedAt = now - 3_600_000L, endedAt = now - 2_100_000L
            ),
            FocusTimerSessionEntity(
                id = 2L, mode = FocusTimerSessionEntity.MODE_POMODORO,
                status = FocusTimerSessionEntity.STATUS_COMPLETED,
                label = "高数", actualDurationMillis = 25 * 60_000L,
                startedAt = now - 1_800_000L, endedAt = now - 300_000L
            )
        )
        assertNotNull(FocusTimerLogic.suggestSubjectSwitch(sessions, "高数", streakThreshold = 2))
        assertNull(FocusTimerLogic.suggestSubjectSwitch(sessions, "英语", streakThreshold = 2))
        assertNull(FocusTimerLogic.suggestSubjectSwitch(sessions, "未分类", streakThreshold = 2))
    }

    @Test
    fun `侦查任务不设暂停超时且到期不加主链不进休息`() {
        val cfg = FocusTimerConfig(scoutMinutes = 5, breakEnabled = true, autoContinue = true)
        val pausedScout = FocusTimerRuntimeState(
            status = TimerStatus.PAUSED,
            track = TimerTrack.CHAIN,
            phase = TimerPhase.FOCUS,
            isScout = true,
            pausedAtMillis = 1_000_000L
        )
        assertNull(FocusTimerLogic.pauseTimeoutAtMillis(pausedScout, cfg))

        val start = 2_000_000L
        val end = start + 5 * 60_000L
        val runningScout = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = TimerTrack.CHAIN,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            isScout = true,
            chainId = 3L,
            nodeId = 12L,
            nodeTitle = "刷课后题",
            startedAtMillis = start,
            segmentStartedAtMillis = start,
            targetDurationMillis = 5 * 60_000L,
            completedFocusRounds = 2
        )
        val outcome = FocusTimerLogic.settleIfExpired(runningScout, cfg, end, nextChainIndex = 10)
        assertNotNull(outcome)
        assertTrue(outcome!!.scoutCompleted)
        assertNull(outcome.completedFocusSession?.chainIndex)
        assertEquals(3L, outcome.completedFocusSession?.chainId)
        assertEquals(12L, outcome.completedFocusSession?.nodeId)
        assertEquals("刷课后题", outcome.completedFocusSession?.label)
        assertNull(outcome.autoStartedNextPhase)
        assertNull(outcome.nextState.pendingBreakPhase)
        assertEquals(TimerStatus.IDLE, outcome.nextState.status)
        assertEquals(2, outcome.nextState.completedFocusRounds)
    }

    @Test
    fun `旧版配置缺少scoutMinutes与chainReadyConfirmEnabled时安全回退`() {
        val old = FocusTimerConfig(scoutMinutes = 0, chainReadyConfirmEnabled = null).effective()
        assertEquals(5, old.scoutMinutes)
        assertTrue(old.isChainReadyConfirmEnabled)
    }

    @Test
    fun `截止正式绑定支持标签展示与到期顺手勾选完成`() {
        val item = FocusLinkedItem(
            type = FocusTimerSessionEntity.LINK_TASK,
            id = 15L,
            title = "提交预习报告"
        )
        assertEquals("截止", item.typeLabel())
        assertEquals("截止", FocusLinkedItem.typeLabelFor(FocusTimerSessionEntity.LINK_TASK))
        assertEquals("日程", FocusLinkedItem.typeLabelFor(FocusTimerSessionEntity.LINK_EVENT))
        assertEquals("待办", FocusLinkedItem.typeLabelFor(FocusTimerSessionEntity.LINK_TODO))
        assertEquals("作业", FocusLinkedItem.typeLabelFor(FocusTimerSessionEntity.LINK_ASSIGNMENT))
        assertEquals("事项", FocusLinkedItem.typeLabelFor(null))
        assertTrue(item.supportsCheckIn)

        val start = 5_000_000L
        val end = start + 25 * 60_000L
        val state = FocusTimerRuntimeState(
            status = TimerStatus.RUNNING,
            track = TimerTrack.FREE,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            startedAtMillis = start,
            segmentStartedAtMillis = start,
            targetDurationMillis = 25 * 60_000L,
            linkedType = FocusTimerSessionEntity.LINK_TASK,
            linkedId = 15L,
            linkedTitle = "提交预习报告"
        )
        assertTrue(state.hasCheckInTarget())
        val outcome = FocusTimerLogic.settleIfExpired(state, FocusTimerConfig(), end)
        assertNotNull(outcome)
        assertEquals(FocusTimerSessionEntity.LINK_TASK, outcome!!.checkInPrompt?.linkedType)
        assertEquals(15L, outcome.checkInPrompt?.linkedId)
        assertEquals("提交预习报告", outcome.checkInPrompt?.linkedTitle)
    }
}
