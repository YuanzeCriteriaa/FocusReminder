package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "focus_rule",
    indices = [
        Index(value = ["packageName"], unique = true),
        Index("enabled"),
        Index(value = ["syncId"], unique = true),
        Index(value = ["notificationId"], unique = true)
    ]
)
data class FocusRuleEntity(
    @PrimaryKey val id: Long,
    val packageName: String,
    val appLabel: String,
    val thresholdMillis: Long,
    val message: String,
    val repeatIntervalMillis: Long,
    val ackText: String?,
    val closeText: String?,
    val shortLeaveGraceMillis: Long,
    val enabled: Boolean = true,
    val notificationId: Int,
    val interventionMode: String? = null,
    val overlayTitle: String? = null,
    val overlayMessage: String? = null,
    val overlayLeaveText: String? = null,
    val overlayDelayText: String? = null,
    val overlayRestText: String? = null,
    val notificationSticky: Boolean = true,
    val swipeSnoozeMinutes: Int = 10,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
