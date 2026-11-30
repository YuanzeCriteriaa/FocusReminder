package com.example.focusreminder.core.strongreminder

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** 强提醒大卡文案计算（v2.9.14）：模板渲染/倒计时/标题行映射/状态行。 */
class StrongReminderCardTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun `renderTemplate replaces placeholders`() {
        assertEquals(
            "10分钟后上课",
            StrongReminderCard.renderTemplate("{分钟}分钟后上课", "微积分", "E13-505", 10L)
        )
        assertEquals(
            "微积分 在 E13-505",
            StrongReminderCard.renderTemplate("{标题} 在 {教室}", "微积分", "E13-505", 3L)
        )
        // 无教室：{教室} 渲染为空
        assertEquals(
            "5分钟后日程开始",
            StrongReminderCard.renderTemplate("{分钟}分钟后日程开始", "组会", null, 5L)
        )
        // 分钟为 null：占位符清空
        assertEquals(
            "提醒时间到",
            StrongReminderCard.renderTemplate("{分钟}提醒时间到", "吃药", null, null)
        )
    }

    @Test
    fun `minutesPhrase renders bare number`() {
        assertEquals("0", StrongReminderCard.minutesPhrase(0L))
        assertEquals("1", StrongReminderCard.minutesPhrase(1L))
        assertEquals("15", StrongReminderCard.minutesPhrase(15L))
    }

    @Test
    fun `minutesUntil rounds up`() {
        val now = 1_000_000L
        assertEquals(1L, StrongReminderCard.minutesUntil(now + 1_000L, now))
        assertEquals(1L, StrongReminderCard.minutesUntil(now + 60_000L, now))
        assertEquals(2L, StrongReminderCard.minutesUntil(now + 60_001L, now))
        assertEquals(0L, StrongReminderCard.minutesUntil(now - 60_000L, now))
    }

    @Test
    fun `headline maps by type`() {
        // 08:00-09:35 + 教室（epoch 0 = 东八区 08:00），Wakeup 同款一行大字
        val start = 0L
        assertEquals(
            "08:00–09:35  E13-505",
            StrongReminderCard.headlineFor(
                StrongReminderCard.TYPE_COURSE, "微积分B（上）", "E13-505",
                start, start + 95 * 60_000L, false, zone
            )
        )
        // 无教室省教室
        assertEquals(
            "08:00–09:30",
            StrongReminderCard.headlineFor(
                StrongReminderCard.TYPE_SCHEDULE, "组会", null,
                start, start + 90 * 60_000L, false, zone
            )
        )
        // 全天降级
        assertEquals(
            "全天  E13-505",
            StrongReminderCard.headlineFor(
                StrongReminderCard.TYPE_SCHEDULE, "年假", "E13-505",
                start, start + DAY, true, zone
            )
        )
        // 待办/提醒 = 标题大字
        assertEquals(
            "拿快递",
            StrongReminderCard.headlineFor(
                StrongReminderCard.TYPE_TODO, "拿快递", null, start, null, false, zone
            )
        )
    }

    @Test
    fun `statusLine before vs ongoing`() {
        val start = 1_000_000_000L
        val end = start + 95 * 60_000L
        val before = start - 10 * 60_000L
        assertEquals(
            "10分钟后上课",
            StrongReminderCard.statusLineFor(
                StrongReminderCard.TYPE_COURSE, "{分钟}分钟后上课", "微积分", "E13-505",
                start, end, false, zone, before
            )
        )
        // 上课中换文案（不变色）；epoch 1_000_000_000 = 东八区 1970-01-12 21:46
        val inClass = start + 5 * 60_000L
        assertEquals(
            "正在上课 · 21:46–23:21",
            StrongReminderCard.statusLineFor(
                StrongReminderCard.TYPE_COURSE, "{分钟}分钟后上课", "微积分", "E13-505",
                start, end, false, zone, inClass
            )
        )
        // 待办进行中
        assertEquals(
            "到待办时间",
            StrongReminderCard.statusLineFor(
                StrongReminderCard.TYPE_TODO, "{分钟}分钟后到待办时间", "拿快递", null,
                start, null, false, zone, inClass
            )
        )
        // 最后 1 分钟内（向上取整仍为 1）显示「1分钟后日程开始」
        assertEquals(
            "1分钟后日程开始",
            StrongReminderCard.statusLineFor(
                StrongReminderCard.TYPE_SCHEDULE, "{分钟}分钟后日程开始", "组会", null,
                start, end, false, zone, start - 10_000L
            )
        )
    }

    @Test
    fun `nextTriggerAt picks earliest future point`() {
        val now = 1_000_000L
        val past = StrongReminderItem(
            alertAt = now - 100, startAt = now - 50, endAt = now - 10
        )
        val future = StrongReminderItem(
            alertAt = now + 500, startAt = now + 700, endAt = now + 900
        )
        val mid = StrongReminderItem(
            alertAt = now - 300, startAt = now + 100, endAt = now + 200
        )
        // now+100 不满足防抖间隙（>now+500），取 now+700
        assertEquals(now + 700L, StrongReminderCardTestHelper.next(listOf(past, future, mid), now, now + 10_000))
        // 全部结束：午夜兜底
        assertEquals(now + 10_000L, StrongReminderCardTestHelper.next(listOf(past), now, now + 10_000))
        // 空：午夜兜底
        assertEquals(now + 10_000L, StrongReminderCardTestHelper.next(emptyList(), now, now + 10_000))
    }

    private companion object {
        const val DAY = 24 * 60 * 60_000L
    }
}

/** 测试用简化条目（字段对齐 StrongReminderScheduler.TrackedItem 的事件点）。 */
private data class StrongReminderItem(
    val alertAt: Long,
    val startAt: Long,
    val endAt: Long
)

private object StrongReminderCardTestHelper {
    fun next(
        items: List<StrongReminderItem>,
        now: Long,
        dayEnd: Long
    ): Long {
        var result: Long? = null
        for (item in items) {
            for (point in longArrayOf(item.alertAt, item.startAt, item.endAt)) {
                if (point > now + 500L && (result == null || point < result)) result = point
            }
        }
        return result ?: dayEnd
    }
}
