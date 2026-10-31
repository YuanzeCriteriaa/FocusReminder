package com.example.focusreminder.core.database

import androidx.room.Entity

@Entity(
    tableName = "focus_monthly_agg",
    primaryKeys = ["yearMonth", "packageName"]
)
data class FocusMonthlyAggEntity(
    val yearMonth: String,
    val packageName: String,
    val totalMillis: Long,
    val sessionCount: Int,
    val source: String
)
