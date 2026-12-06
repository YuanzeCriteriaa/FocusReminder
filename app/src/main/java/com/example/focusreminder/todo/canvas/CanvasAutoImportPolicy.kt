package com.example.focusreminder.todo.canvas

/**
 * Canvas 自动导入（v2.9.15）判定规则，纯函数便于单测：
 * - 夜间窗口 [23:00, 8:00) 不跑，白天每小时一次；
 * - 连续失败达到阈值发一次提醒通知，成功后计数清零；
 * - 应用启动时距上次自动成功 ≥2h 且处于白天则补导一次（隔夜 Doze/进程被杀的兜底）。
 */
object CanvasAutoImportPolicy {

    /** 夜间窗口起点（含）与终点（不含）：23:00–8:00。 */
    const val NIGHT_START_HOUR = 23
    const val NIGHT_END_HOUR = 8

    /** 连续失败达到该次数后发一次提醒通知；之后不再重复，直到成功清零后重新累计。 */
    const val FAIL_NOTIFY_THRESHOLD = 3

    /** 距上次成功该时长以上视为隔夜/久未同步，启动时补导一次。 */
    const val CATCH_UP_AFTER_MS: Long = 2 * 60 * 60 * 1000L

    fun isNight(hour: Int): Boolean = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR

    fun shouldNotifyFailure(failCount: Int): Boolean = failCount == FAIL_NOTIFY_THRESHOLD

    fun catchUpNeeded(lastSuccessAt: Long, nowMillis: Long): Boolean =
        lastSuccessAt == 0L || nowMillis - lastSuccessAt >= CATCH_UP_AFTER_MS
}
