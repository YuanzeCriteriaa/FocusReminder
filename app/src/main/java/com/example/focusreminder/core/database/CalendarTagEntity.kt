package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_tag",
    indices = [
        Index(value = ["name"], unique = true),
        Index(value = ["syncId"], unique = true)
    ]
)
data class CalendarTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val color: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
