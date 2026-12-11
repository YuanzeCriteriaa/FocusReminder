package com.example.focusreminder.core.strongreminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.IcsEventEntity
import com.example.focusreminder.core.notification.PageDisplayConfig
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * 强提醒（v2.9.14）链式调度：照 TimetableFocusScheduler（v2.9.7）模板——
 * 触发后 reconcile（全量重放当前应处状态的卡片：弹卡/换文案/撤卡，OnlyAlertOnce
 * 保证换文案不重响），再排下一个事件点，链随触发自续。
 *
 * 链只托管两类「没有独立到点通知」的条目：
 * - ICS 课程（strongReminderEnabled）：lead 弹卡 → startAt 换「正在上课」→ endAt 撤卡；
 * - 非重复手动日程：有提醒行的用原提醒时刻弹卡（原通知由 CalendarReminderReceiver
 *   拦截跳过），无提醒行的用全局提前量；startAt/endAt 同上。
 * 待办/提醒有自身到点闹钟，在各 Receiver/Notification 入口拦截替换，不走本链。
 *
 * 固定 REQUEST_CODE 44001（避开 43001 专注链 / 2_000_000+ 截止段）。
 * TTS 每个实例只播一次（spoken key 去重，存 SharedPreferences）。
 */
object StrongReminderScheduler {
    private const val ACTION = "com.example.focusreminder.strongreminder.ACTION_STRONG_TICK"
    private const val REQUEST_CODE = 44001
    private const val MIN_GAP_MILLIS = 500L
    private const val PREFS = "strong_reminder_runtime"
    private const val KEY_SPOKEN = "spoken_keys"

    /** 课表边界滚动窗口：每次 reconcile 向前看 8 天（同课表联动）。 */
    private const val LOOKAHEAD_DAYS = 8L
    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

    /** 链上托管条目的一个实例。occurrenceKey 区分同条目不同实例（取 startAt）。 */
    data class TrackedItem(
        val type: String,
        val itemId: Long,
        val occurrenceKey: Long,
        /** 弹卡时刻：ICS/无提醒行日程 = startAt-lead，有提醒行日程 = 原提醒时刻。 */
        val alertAt: Long,
        val startAt: Long,
        val endAt: Long,
        val colorHex: String?,
        val title: String,
        val room: String?,
        val allDay: Boolean
    )

    fun scheduleNext(context: Context, triggerAtMillis: Long) {
        if (triggerAtMillis <= System.currentTimeMillis() + MIN_GAP_MILLIS) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, StrongReminderReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, StrongReminderReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
    }

    /**
     * 对账 + 重放 + 排下一条：唯一状态入口（闹钟触发/开机/导入/保存/设置变更都调，幂等）。
     * 总开关关闭：撤掉所有链托管卡并停链（条目开关/颜色保留）。
     * Mutex 串行：写路径回调/显式调用可能并发进来，交错执行会用旧数据撤掉刚弹的卡。
     */
    private val reconcileMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun reconcileAndSchedule(context: Context) {
        android.util.Log.d("StrongRem", "reconcileAndSchedule enter")
        reconcileMutex.withLock { reconcileLocked(context) }
        android.util.Log.d("StrongRem", "reconcileAndSchedule done")
    }

    /** 轮次节流：启动/保存/导入会连环触发 reconcile，密集同 id notify 会触发
     *  ColorOS 通知洪水丢弃（弹后秒撤）。2 秒内的后续轮直接跳过。 */
    private var lastReplayAt = 0L

    private suspend fun reconcileLocked(context: Context) {
        val now0 = System.currentTimeMillis()
        if (now0 - lastReplayAt < 2_000L) {
            android.util.Log.d("StrongRem", "reconcile skipped (throttled)")
            return
        }
        lastReplayAt = now0
        val app = context.applicationContext as? FocusBookApplication ?: return
        val container = app.container
        val config = StrongReminderConfig.load(context)
        val now = System.currentTimeMillis()

        if (!config.masterEnabled) {
            cancelAllTracked(context, container, config, now)
            cancel(context)
            return
        }

        // v2.9.21：链托管条目（课程/日程）全部属日历页，日历页「隐藏·静默」
        // 等同总开关关——撤卡停链；恢复显示后由设置变更触发的 reconcile 续链。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) {
            cancelAllTracked(context, container, config, now)
            cancel(context)
            return
        }

        val items = collectTrackedItems(context, container, config, now)
        android.util.Log.d("StrongRem", "reconcile items=${items.size} lead=${config.leadMinutes} master=${config.masterEnabled} " +
            items.joinToString(";") { "${it.type}/${it.itemId}/${it.title}: alert=${it.alertAt} start=${it.startAt}" })
        replay(context, config, items, now)
        val next = nextTriggerAt(items, now, nextMidnight(now))
        if (next != null) {
            scheduleNext(context, next)
        } else {
            cancel(context)
        }
    }

    /** 该条目实例的按名规则覆盖（文案/播报/提前量）。 */
    private fun ruleFor(context: Context, type: String, title: String?): StrongNameRules.Overrides? {
        val rule = title?.let { StrongNameRules.get(context, type, it) }
        android.util.Log.d("StrongRem", "ruleFor type=$type title=$title -> $rule")
        return rule
    }

    /** 链托管的全部条目实例（8 天窗口内）。 */
    internal suspend fun collectTrackedItems(
        context: Context,
        container: com.example.focusreminder.core.di.AppContainer,
        config: StrongReminderConfig.Config,
        now: Long
    ): List<TrackedItem> {
        val zone = ZoneId.systemDefault()
        val database = container.database
        val windowStart = now - DAY_MILLIS
        val windowEnd = now + LOOKAHEAD_DAYS * DAY_MILLIS
        val result = ArrayList<TrackedItem>()

        // ICS 课程：occurrences 展开 + 实体开关/颜色映射（uid 在导入时已回填到实体）
        val icsEntities = database.icsEventDao().loadAll()
        val icsById: Map<Long, IcsEventEntity> = icsEntities.associateBy { it.id }
        val occurrences = container.icsRepository.occurrencesBetween(windowStart, windowEnd)
        for (o in occurrences) {
            val entity = icsById[o.eventId] ?: continue
            if (!entity.strongReminderEnabled) continue
            // 按名规则的提前量覆盖全局（课程类，无提醒时刻条目的唯一 lead 来源）
            val leadMillis = (ruleFor(context, StrongReminderCard.TYPE_COURSE, o.title)?.leadMinutes
                ?: config.leadMinutes).coerceAtLeast(0) * 60_000L
            result += TrackedItem(
                type = StrongReminderCard.TYPE_COURSE,
                itemId = entity.id,
                occurrenceKey = o.startAt,
                alertAt = o.startAt - leadMillis,
                startAt = o.startAt,
                endAt = o.endAt,
                colorHex = entity.strongReminderColor,
                title = o.title,
                room = o.location,
                allDay = o.allDay
            )
        }

        // 非重复手动日程：重复日程的实例展开无现成逻辑，走 fire 分派降级（HANDOFF 记录）
        val events: List<CalendarEventEntity> = database.calendarEventDao().loadAll()
        for (event in events) {
            if (!event.enabled || !event.strongReminderEnabled) continue
            if (event.recurrenceFrequency != null) continue
            if (event.endAt <= windowStart || event.startAt >= windowEnd) continue
            val reminderAt = database.calendarReminderDao()
                .findForItem(com.example.focusreminder.calendar.data.CalendarRepository.ITEM_EVENT, event.id)
                .firstOrNull { it.enabled && it.absoluteAt != null && it.absoluteAt > now - DAY_MILLIS }
                ?.absoluteAt
            val leadMillis = (ruleFor(context, StrongReminderCard.TYPE_SCHEDULE, event.title)?.leadMinutes
                ?: config.leadMinutes).coerceAtLeast(0) * 60_000L
            result += TrackedItem(
                type = StrongReminderCard.TYPE_SCHEDULE,
                itemId = event.id,
                occurrenceKey = event.startAt,
                alertAt = reminderAt ?: (event.startAt - leadMillis),
                startAt = event.startAt,
                endAt = event.endAt,
                colorHex = event.strongReminderColor,
                title = event.title,
                room = event.location,
                allDay = event.allDay
            )
        }
        return result
    }

    /**
     * 全量重放：对每个实例按 now 判断应处状态（未弹/倒计时中/进行中/已结束），
     * post/cancel 全幂等（同 id + setOnlyAlertOnce → 换文案不重响）。
     * TTS 只在「倒计时首弹」时播，spoken key 去重。
     */
    internal suspend fun replay(
        context: Context,
        config: StrongReminderConfig.Config,
        items: List<TrackedItem>,
        now: Long
    ) {
        val zone = ZoneId.systemDefault()
        val dndActive = isDndActive(context)
        val spoken = loadSpokenKeys(context)
        var spokenDirty = false
        for (item in items) {
            val id = StrongReminderNotification.notificationId(item.type, item.itemId, item.occurrenceKey)
            when {
                now < item.alertAt -> {
                    android.util.Log.d("StrongRem", "branch CANCEL-early id=$id ${item.title}")
                    StrongReminderNotification.cancel(context, item.type, item.itemId, item.occurrenceKey)
                }
                now < item.startAt -> {
                    val key = spokenKey(item)
                    val firstTime = !spoken.contains(key)
                    android.util.Log.d("StrongRem", "branch POP id=$id ${item.title} first=$firstTime")
                    // 首弹响铃、重放轮静默原地更新（OnlyAlertOnce 开关，见 post）——
                    // 同 id 高频 cancel+notify 会触发 ColorOS 通知洪水丢弃
                    val spec = buildSpec(context, item, config, zone, now, dndActive, silent = !firstTime)
                    StrongReminderNotification.post(context, spec, ongoing = true)
                    if (firstTime) {
                        spoken += key
                        spokenDirty = true
                        // 免扰默认不播（speakFromAlarm 内按 ttsWhenDnd 再判），链侧只管去重与静默
                        if (spec.ttsText.isNotBlank()) {
                            StrongTtsService.speakFromAlarm(context, spec.ttsText)
                        }
                    }
                }
                now < item.endAt -> {
                    android.util.Log.d("StrongRem", "branch ONGOING id=$id ${item.title}")
                    val spec = buildSpec(context, item, config, zone, now, dndActive, silent = true)
                    StrongReminderNotification.post(context, spec, ongoing = true)
                }
                else -> {
                    android.util.Log.d("StrongRem", "branch CANCEL-done id=$id ${item.title}")
                    StrongReminderNotification.cancel(context, item.type, item.itemId, item.occurrenceKey)
                }
            }
        }
        if (spokenDirty) saveSpokenKeys(context, spoken, now)
    }

    private fun buildSpec(
        context: Context,
        item: TrackedItem,
        config: StrongReminderConfig.Config,
        zone: ZoneId,
        now: Long,
        dndActive: Boolean,
        silent: Boolean
    ): StrongCardSpec {
        val rule = ruleFor(context, item.type, item.title)
        val headline = StrongReminderCard.headlineFor(
            item.type, item.title, item.room, item.startAt, item.endAt, item.allDay, zone
        )
        val timeText = if (item.allDay) "全天" else StrongReminderCard.formatRange(item.startAt, item.endAt, zone)
        val subtitle = StrongReminderCard.subtitleFor(item.type, item.title, timeText)
        val statusLine = StrongReminderCard.statusLineFor(
            item.type, rule?.template ?: config.templateFor(item.type), item.title, item.room,
            item.startAt, item.endAt, item.allDay, zone, now
        )
        val ttsTemplate = rule?.ttsTemplate?.trim() ?: config.ttsTemplate.trim()
        val ttsText = if (ttsTemplate.isNotEmpty()) {
            StrongReminderCard.renderTemplate(
                ttsTemplate, item.title, item.room,
                StrongReminderCard.minutesUntil(item.startAt, now)
            )
        } else {
            "${subtitle}，${statusLine}"
        }
        return StrongCardSpec(
            type = item.type,
            typeCode = StrongReminderCard.typeCode(item.type),
            itemId = item.itemId,
            occurrenceKey = item.occurrenceKey,
            headline = headline,
            subtitle = subtitle,
            statusLine = statusLine,
            cornerText = if (dndActive) StrongReminderCard.CORNER_DND else timeText,
            colorHex = item.colorHex,
            route = "calendar",
            showFocusButton = item.type == StrongReminderCard.TYPE_COURSE,
            showDoneButton = false,
            ttsText = if (silent) "" else ttsText,
            silent = silent
        )
    }

    /** 下一个事件点：所有实例的 alertAt/startAt/endAt 中 > now 的最小者；无则午夜兜底滚动窗口。 */
    internal fun nextTriggerAt(items: List<TrackedItem>, now: Long, dayEndMillis: Long): Long? {
        var next: Long? = null
        for (item in items) {
            for (point in longArrayOf(item.alertAt, item.startAt, item.endAt)) {
                if (point > now + MIN_GAP_MILLIS && (next == null || point < next)) next = point
            }
        }
        return next ?: dayEndMillis
    }

    private fun nextMidnight(now: Long): Long {
        val zone = ZoneId.systemDefault()
        val tomorrow = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone).plusDays(1)
        return tomorrow.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    private suspend fun cancelAllTracked(
        context: Context,
        container: com.example.focusreminder.core.di.AppContainer,
        config: StrongReminderConfig.Config,
        now: Long
    ) {
        for (item in collectTrackedItems(context, container, config, now)) {
            StrongReminderNotification.cancel(context, item.type, item.itemId, item.occurrenceKey)
        }
    }

    private fun isDndActive(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        val filter = nm?.currentInterruptionFilter
            ?: android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        return filter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
    }

    private fun spokenKey(item: TrackedItem): String =
        "${item.type}:${item.itemId}:${item.occurrenceKey}"

    private fun loadSpokenKeys(context: Context): MutableSet<String> =
        prefs(context).getStringSet(KEY_SPOKEN, emptySet())?.toMutableSet() ?: mutableSetOf()

    /** 只保留 3 天内的 key，防集合无限增长。 */
    private fun saveSpokenKeys(context: Context, keys: Set<String>, now: Long) {
        val horizon = now - 3 * DAY_MILLIS
        val kept = keys.filter { key ->
            key.split(":").lastOrNull()?.toLongOrNull()?.let { it > horizon } ?: true
        }.toSet()
        prefs(context).edit().putStringSet(KEY_SPOKEN, kept).apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** 闹钟触发：重放当前状态 + 排下一条事件点。 */
class StrongReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STRONG_TICK) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                runCatching { StrongReminderScheduler.reconcileAndSchedule(context) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_STRONG_TICK =
            "com.example.focusreminder.strongreminder.ACTION_STRONG_TICK"
    }
}
