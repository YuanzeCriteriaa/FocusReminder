package com.example.focusreminder

import android.content.Context
import android.content.SharedPreferences

/**
 * 记录每条规则的会话累计时间与最近一次提醒/确认时间，
 * 用于判断“停留时长”以及去重提醒。
 *
 * 每个规则独立维护自己的状态，互不影响：
 *  - start_$id：当前“连续在场”段的起点（在场时存在，离开时删除）
 *  - accum_$id：已累计（已冻结）的在场毫秒数，用于“短离开暂停后续算”
 *  - lastLeft_$id：最近一次离开目标应用的系统时间戳，用于判断短/长离开
 *  - notified_$id / ack_$id：提醒去重时间与已确认状态
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 获取该规则累计的总在场毫秒（含当前段）。
     * 若处于在场状态（有 start），则返回 accumulated + (now - start)；
     * 否则返回已冻结的 accumulated。
     */
    fun getTotalElapsed(ruleId: Long, now: Long): Long {
        val accum = getAccumulated(ruleId)
        val start = getStart(ruleId)
        val total = if (start != 0L) accum + (now - start) else accum
        return total.coerceAtLeast(0L)
    }

    /**
     * 开始/继续一段在场计时。
     *  - 若已在场（已有 start）：沿用现有起点，保持连续累计。
     *  - 若不在场（start==0）但有已冻结累计，且距上次离开 ≤ graceMillis（短离开）：
     *    续算——把起点设为 now - accum 以“物化”已累计，并清掉 accumulated（已被折入起点）。
     *  - 若不在场且距上次离开 > graceMillis（长离开）：重置累计，从 now 重新开始。
     *  - 完全无累计：从 now 新建起点。
     */
    fun enter(ruleId: Long, now: Long, graceMillis: Long): Long {
        val start = getStart(ruleId)
        if (start != 0L) {
            // 已在场：沿用现有起点（连续累计），不清累计。
            return start
        }
        val accum = getAccumulated(ruleId)
        if (accum <= 0L) {
            // 无累计：直接建起点
            setStart(ruleId, now)
            return now
        }
        val lastLeft = prefs.getLong("lastLeft_$ruleId", 0L)
        if (lastLeft != 0L && now - lastLeft > graceMillis) {
            // 长离开：彻底重置，清掉累计与离开时间
            resetRule(ruleId)
            setStart(ruleId, now)
            return now
        }
        // 短离开：保留 accumulated，只为本次重新进入新建 start。
        // 不能把 start 设为 now - accum，否则下次 pause 记录的分段会再次包含
        // 已保存过的累计时间，造成统计重复（日均超过 24 小时）。
        setStart(ruleId, now)
        prefs.edit().remove("lastLeft_$ruleId").apply()
        return now
    }

    /** 当前该规则的在场起点；不存在返回 0 */
    fun getStart(ruleId: Long): Long = prefs.getLong("start_$ruleId", 0L)

    private fun setStart(ruleId: Long, t: Long) {
        prefs.edit().putLong("start_$ruleId", t).apply()
    }

    /** 已冻结的累计毫秒 */
    fun getAccumulated(ruleId: Long): Long = prefs.getLong("accum_$ruleId", 0L)

    /** 最近一次离开目标应用的时刻；从未离开返回 0 */
    fun getLastLeft(ruleId: Long): Long = prefs.getLong("lastLeft_$ruleId", 0L)

    /**
     * 暂停该规则：把当前在场段（now - start）折入 accumulated，删掉 start，
     * 记录离开时刻。之后返回 true 表示成功暂停；若原本就不在场则无事发生。
     */
    fun pause(ruleId: Long, now: Long) {
        val start = getStart(ruleId)
        if (start == 0L) return   // 不在场，无需暂停
        val toAdd = now - start
        if (toAdd > 0L) {
            prefs.edit()
                .putLong("accum_$ruleId", getAccumulated(ruleId) + toAdd)
                .apply()
        }
        prefs.edit()
            .remove("start_$ruleId")
            .putLong("lastLeft_$ruleId", now)
            .apply()
    }

    /** 彻底重置单个规则的全部会话状态（离开超时 / 用户确认后调用） */
    fun resetRule(ruleId: Long) {
        prefs.edit().apply {
            remove("start_$ruleId")
            remove("accum_$ruleId")
            remove("lastLeft_$ruleId")
            remove("notified_$ruleId")
            remove("ack_$ruleId")
            remove("snoozeUntil_$ruleId")
        }.apply()
    }

    /** 仅保留“已确认”状态，但清掉累计/起点（确认按钮点击后调用，resetRule 的轻量版） */
    fun resetTiming(ruleId: Long) {
        prefs.edit().apply {
            remove("start_$ruleId")
            remove("accum_$ruleId")
            remove("lastLeft_$ruleId")
            remove("snoozeUntil_$ruleId")
        }.apply()
    }

    fun getLastNotified(ruleId: Long): Long? {
        val v = prefs.getLong("notified_$ruleId", 0L)
        return if (v == 0L) null else v
    }

    fun markNotified(ruleId: Long, now: Long) {
        prefs.edit().putLong("notified_$ruleId", now).apply()
    }

    fun clearNotified(ruleId: Long) {
        prefs.edit().remove("notified_$ruleId").apply()
    }

    fun getSnoozeUntil(ruleId: Long): Long = prefs.getLong("snoozeUntil_$ruleId", 0L)

    fun setSnoozeUntil(ruleId: Long, until: Long) {
        prefs.edit().putLong("snoozeUntil_$ruleId", until).apply()
    }

    /** 记录并读取“已确认”状态（点了“我知道了”后置为 true） */
    fun markAcknowledged(ruleId: Long, ack: Boolean = true) {
        prefs.edit().putBoolean("ack_$ruleId", ack).apply()
    }

    fun isAcknowledged(ruleId: Long): Boolean = prefs.getBoolean("ack_$ruleId", false)

    /** 是否仍有未处理完成的“在场/累计”会话（任一规则有 start 或 accum） */
    fun hasActiveSession(): Boolean {
        return prefs.all.keys.any {
            it.startsWith("start_") || it.startsWith("accum_")
        }
    }

    /** 清空所有会话状态（监控整体停止时调用，彻底清空） */
    fun clearActive() {
        val keys = prefs.all.keys.filter {
            it.startsWith("start_") ||
                it.startsWith("accum_") ||
                it.startsWith("lastLeft_") ||
                it.startsWith("notified_") ||
                it.startsWith("ack_") ||
                it.startsWith("snoozeUntil_")
        }
        if (keys.isNotEmpty()) {
            val e = prefs.edit()
            keys.forEach { e.remove(it) }
            e.apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "focus_reminder_session"
    }
}
