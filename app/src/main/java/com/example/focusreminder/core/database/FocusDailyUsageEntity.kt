package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "focus_daily_usage",
    primaryKeys = ["date", "packageName"],
    indices = [Index("date")]
)
data class FocusDailyUsageEntity(
    val date: String,
    val packageName: String,
    val totalMillis: Long,
    val source: String,
    val updatedAt: Long
)
