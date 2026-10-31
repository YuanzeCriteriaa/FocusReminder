package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "book_account",
    indices = [
        Index(value = ["name"], unique = true),
        Index(value = ["syncId"], unique = true)
    ]
)
data class BookAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val type: String,
    val icon: String? = null,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
