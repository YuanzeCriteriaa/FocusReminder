package com.example.focusreminder.core.notification

/**
 * 跨模块通知 ID 分段，避免专注、日历、记账、系统告警互相覆盖。
 * 规则类通知使用各模块的小整数段；固定摘要使用 90xxx。
 */
object NotificationIds {
    const val FOCUS_RULE_START = 1
    const val FOCUS_RULE_END = 9_999

    const val CALENDAR_START = 10_000
    const val CALENDAR_END = 19_999

    const val BOOKKEEPING_START = 20_000
    const val BOOKKEEPING_END = 29_999

    const val REMINDER_START = 30_000
    const val REMINDER_END = 39_999

    const val TODO_STRONG_START = 40_000
    const val TODO_STRONG_END = 89_999
    const val TODO_NORMAL_START = 100_000
    const val TODO_NORMAL_END = 149_999
    const val TODO_WINDOW_START = 150_000
    const val TODO_WINDOW_END = 199_999
    // 旧版段宽只有 1000（todoId % 999），相差 999 的两条待办互顶通知；扩到 5 万槽位后
    // 活跃待办间碰撞概率可忽略。旧段 40000-42999 仍包含在新强提醒段内，升级后可被清理。

    /** 焦点规则段顶部预留的异常兜底子段：真实规则顺序分配极难到达，两个异常规则互撞概率 1/199。 */
    const val FOCUS_RULE_FALLBACK_START = 9_801
    const val FOCUS_RULE_FALLBACK_END = 9_999

    const val HEALTH = 90_001
    const val DAILY_SUMMARY = 90_002
    const val BOOK_DRAFT = 90_003
    // Canvas 作业自动导入（v2.9.15）：新增作业/连续失败提醒，可划掉
    const val CANVAS_AUTO_IMPORT = 90_004

    // 91xxx 固定段：课表联动专注（v2.9.7）
    const val TIMETABLE_FOCUS = 91_001

    // 92xxx 固定段：专注计时（v2.15.0）。常驻计时、到点提醒与切出提醒均不进 isStrongReminderId。
    const val FOCUS_TIMER_ONGOING = 92_001
    const val FOCUS_TIMER_DONE = 92_002
    const val FOCUS_TIMER_LEAVE_ALERT = 92_003

    // 200xxx 段：独立作业模块（v2.9.9）。200_001 固定汇总常驻；200_100 起按作业分
    // 截止强提醒（进 APP 统一清理）。
    const val ASSIGNMENT_SUMMARY = 200_001
    const val ASSIGNMENT_DUE_START = 200_100
    const val ASSIGNMENT_DUE_END = 249_999

    // 250xxx 段：截止到点强提醒（v2.9.11）。与作业到点分段，避免两侧 id 取模互撞。
    const val TASK_DUE_START = 250_000
    const val TASK_DUE_END = 299_999

    // 300xxx 段：强提醒大卡（v2.9.14）。四类条目（课程/日程/待办/提醒）混用；
    // 宽空间映射（itemId×4099 + 分钟级 occurrenceKey 量化，空间约 200 万）——
    // 旧版 50_000 槽哈希实测两对键撞同一 id：未到提前量的课清理时会撤掉已弹课程的卡。
    // 大卡生命周期由链式闹钟自动撤，不进 isStrongReminderId（避免进 APP 被统一清理误撤）。
    const val STRONG_REMINDER_START = 300_000
    const val STRONG_REMINDER_END = 2_299_999

    fun strongReminderNotificationId(typeCode: Int, itemId: Long, occurrenceKey: Long): Int {
        val span = STRONG_REMINDER_END - STRONG_REMINDER_START + 1
        // 不能走 spreadNotificationOffset：其输出域只有 50_000，宽 span 形同虚设
        //（实测与其他段的待办清理 cancel 相撞）。这里直接对混合值取模，输出域=全段。
        val mixed = itemId * 1_000_003L + (occurrenceKey / 60_000L) * 7L + typeCode * 777_777_777L
        val v = mixed % span
        return STRONG_REMINDER_START + (if (v < 0) v + span else v).toInt()
    }

    fun assignmentDueNotificationId(assignmentId: Long): Int {
        val span = ASSIGNMENT_DUE_END - ASSIGNMENT_DUE_START + 1
        return ASSIGNMENT_DUE_START + (assignmentId % span).toInt()
    }

    fun taskDueNotificationId(taskId: Long): Int {
        val span = TASK_DUE_END - TASK_DUE_START + 1
        return TASK_DUE_START + (taskId % span).toInt()
    }

    /**
     * 强提醒覆盖的 ID 段：专注规则提醒、日历事件提醒、定时条目提醒、
     * 健康告警与强提醒待办。这些通知不可划掉，进入 APP 时统一定点清理；
     * 每日汇总（90_002）、支付草稿（90_003）与普通待办不在其列。
     * 「时间段」待办的常驻通知（42xxx）也不在此列：它应持续到窗口结束，
     * 进入 APP 只完成操作，不应提前撤掉常驻提醒。
     * 作业汇总常驻（200_001）同样不在其列：它要一直挂到无未完成条目，
     * 进 APP 不撤；作业截止强提醒（200_100+）与截止到点提醒（250xxx）在其列，
     * 进 APP 即清理。
     */
    fun isStrongReminderId(id: Int): Boolean =
        id == HEALTH ||
            id in FOCUS_RULE_START..FOCUS_RULE_END ||
            id in CALENDAR_START..CALENDAR_END ||
            id in REMINDER_START..REMINDER_END ||
            id in TODO_STRONG_START..TODO_STRONG_END ||
            id in ASSIGNMENT_DUE_START..ASSIGNMENT_DUE_END ||
            id in TASK_DUE_START..TASK_DUE_END

    /** 待办通知 ID：强提醒、普通与时间段常驻分开，避免互相覆盖。 */
    fun todoNotificationId(todoId: Long, strong: Boolean, window: Boolean = false): Int {
        val offset = spreadNotificationOffset(todoId)
        return when {
            window -> TODO_WINDOW_START + offset
            strong -> TODO_STRONG_START + offset
            else -> TODO_NORMAL_START + offset
        }
    }

    /** 焦点规则通知 ID 的异常兜底：规则未分配到 ID 时映射到段顶专用子段，避开正常规则的顺序 ID。 */
    fun focusRuleFallbackNotificationId(ruleId: Long): Int {
        val offset = spreadNotificationOffset(ruleId)
        val span = FOCUS_RULE_FALLBACK_END - FOCUS_RULE_FALLBACK_START + 1
        return FOCUS_RULE_FALLBACK_START + (offset % span)
    }

    /** splitmix64 终态混合：把自增主键打散，确定性（重启/升级后 cancel 能对上同一 ID）。 */
    private fun spreadNotificationOffset(key: Long): Int {
        // 常量用十进制负数表示对应的无符号 64 位黄金常数（超出 Long.MAX 的字面量不可直接写）。
        var z = key - 7046029254386373131L // 0x9E3779B97F4A7C15
        z = (z xor (z ushr 30)) * -4658895280553007687L // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -7723592293120276977L // 0x94D049BB133111EB
        z = z xor (z ushr 31)
        return (((z % SPAN) + SPAN) % SPAN).toInt()
    }

    private const val SPAN = 50_000L
}
