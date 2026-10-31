package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "book_category",
    indices = [
        Index("kind"),
        Index("parentId"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class BookCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val kind: String,
    val parentId: Long? = null,
    val icon: String? = null,
    val color: String? = null,
    val sortOrder: Int = 0,
    val builtIn: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
