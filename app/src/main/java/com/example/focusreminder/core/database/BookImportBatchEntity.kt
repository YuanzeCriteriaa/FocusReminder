package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "book_import_batch",
    indices = [Index("importedAt")]
)
data class BookImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val source: String,
    val fileType: String,
    val importedAt: Long,
    val totalRows: Int,
    val insertedCount: Int,
    val duplicateCount: Int,
    val skippedCount: Int,
    val invalidCount: Int,
    val expenseCents: Long,
    val incomeCents: Long,
    val undone: Boolean = false
)
