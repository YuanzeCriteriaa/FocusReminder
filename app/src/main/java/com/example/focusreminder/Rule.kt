package com.example.focusreminder

import org.json.JSONObject

/**
 * 一条提醒规则：
 * @param packageName 目标应用包名
 * @param appLabel 应用显示名称（用于展示）
 * @param thresholdMillis 停留超过该时长触发提醒
 * @param message 提醒内容（自定义）
 * @param repeatIntervalMillis 未确认时的重复提醒间隔；0 表示不重复（只提醒一次）
 * @param ackText 通知按钮1（确认/停止）文字；null 或空表示不显示该按钮
 * @param closeText 通知按钮2（确认并返回桌面）文字；null 或空表示不显示该按钮
 * @param shortLeaveGraceMillis 短离开宽限时长（离开不超过该时长回场则续算不重置）；0~60 分钟
 * @param notificationId 稳定的通知 ID（1..9999），避免毫秒 id 截断碰撞
 */
data class Rule(
    val id: Long,
    val packageName: String,
    val appLabel: String,
    val thresholdMillis: Long,
    val message: String,
    val repeatIntervalMillis: Long = 0L,
    val ackText: String? = "我知道了",
    val closeText: String? = "那我走？",
    val shortLeaveGraceMillis: Long = DEFAULT_SHORT_LEAVE_GRACE_MS,
    val notificationId: Int = 0,
    val enabled: Boolean = true,
    val notificationSticky: Boolean = true,
    val swipeSnoozeMinutes: Int = DEFAULT_SWIPE_SNOOZE_MINUTES,
    val interventionMode: String? = null,
    val overlayTitle: String? = null,
    val overlayMessage: String? = null,
    val overlayLeaveText: String? = null,
    val overlayDelayText: String? = null,
    val overlayRestText: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val syncId: String = ""
) {
    val strongMode: Boolean
        get() = interventionMode != MODE_NOTIFY

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("packageName", packageName)
        put("appLabel", appLabel)
        put("thresholdMillis", thresholdMillis)
        put("message", message)
        put("repeatIntervalMillis", repeatIntervalMillis)
        put("ackText", ackText ?: JSONObject.NULL)
        put("closeText", closeText ?: JSONObject.NULL)
        put("shortLeaveGraceMillis", shortLeaveGraceMillis)
        put("notificationId", notificationId)
        put("enabled", enabled)
        put("notificationSticky", notificationSticky)
        put("swipeSnoozeMinutes", swipeSnoozeMinutes)
        put("interventionMode", interventionMode ?: JSONObject.NULL)
        put("overlayTitle", overlayTitle ?: JSONObject.NULL)
        put("overlayMessage", overlayMessage ?: JSONObject.NULL)
        put("overlayLeaveText", overlayLeaveText ?: JSONObject.NULL)
        put("overlayDelayText", overlayDelayText ?: JSONObject.NULL)
        put("overlayRestText", overlayRestText ?: JSONObject.NULL)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("syncId", syncId)
    }

    companion object {
        /** 默认短离开宽限：10 分钟（毫秒），范围 0~60 分钟 */
        const val DEFAULT_SHORT_LEAVE_GRACE_MS = 10 * 60 * 1000L
        const val SHORT_LEAVE_GRACE_MIN = 0L
        const val SHORT_LEAVE_GRACE_MAX_MIN = 60L

        const val MODE_STRONG = "STRONG"
        const val MODE_NOTIFY = "NOTIFY"
        const val DEFAULT_SWIPE_SNOOZE_MINUTES = 10

        fun fromJson(o: JSONObject): Rule = Rule(
            id = o.getLong("id"),
            packageName = o.getString("packageName"),
            appLabel = o.optString("appLabel", o.getString("packageName")),
            thresholdMillis = o.getLong("thresholdMillis"),
            message = o.getString("message"),
            repeatIntervalMillis = o.optLong("repeatIntervalMillis", 0L),
            ackText = if (o.has("ackText"))
                (if (o.isNull("ackText")) null else o.optString("ackText")) else "我知道了",
            closeText = if (o.has("closeText"))
                (if (o.isNull("closeText")) null else o.optString("closeText")) else "那我走？",
            shortLeaveGraceMillis = o.optLong(
                "shortLeaveGraceMillis",
                DEFAULT_SHORT_LEAVE_GRACE_MS
            ),
            notificationId = o.optInt("notificationId", 0),
            enabled = o.optBoolean("enabled", true),
            notificationSticky = o.optBoolean("notificationSticky", true),
            swipeSnoozeMinutes = o.optInt(
                "swipeSnoozeMinutes",
                DEFAULT_SWIPE_SNOOZE_MINUTES
            ).coerceAtLeast(1),
            interventionMode = o.optNullableString("interventionMode"),
            overlayTitle = o.optNullableString("overlayTitle"),
            overlayMessage = o.optNullableString("overlayMessage"),
            overlayLeaveText = o.optNullableString("overlayLeaveText"),
            overlayDelayText = o.optNullableString("overlayDelayText"),
            overlayRestText = o.optNullableString("overlayRestText"),
            createdAt = o.optLong("createdAt", 0L),
            updatedAt = o.optLong("updatedAt", 0L),
            syncId = o.optString("syncId", "")
        )

        private fun JSONObject.optNullableString(key: String): String? =
            if (has(key) && !isNull(key)) optString(key) else null
    }
}
