package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "book_budget",
    indices = [
        Index("categoryId"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class BookBudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val scopeType: String,
    val categoryId: Long? = null,
    val monthlyLimitCents: Long,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
