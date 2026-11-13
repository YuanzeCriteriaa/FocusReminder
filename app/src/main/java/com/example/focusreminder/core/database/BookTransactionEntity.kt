package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "book_transaction",
    indices = [
        Index("type"),
        Index("occurredAt"),
        Index("accountId"),
        Index("categoryId"),
        Index("merchant"),
        Index("merchantOrderNo"),
        Index("importBatchId"),
        Index("refundOfTransactionId"),
        Index("matchStatus"),
        Index(value = ["dedupKey"], unique = true),
        Index(value = ["syncId"], unique = true)
    ]
)
data class BookTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String,
    val amountCents: Long,
    val occurredAt: Long,
    val accountId: Long? = null,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val merchant: String = "",
    val description: String? = null,
    val note: String? = null,
    val source: String,
    val externalId: String? = null,
    val merchantOrderNo: String? = null,
    val dedupKey: String,
    val importBatchId: Long? = null,
    val refundOfTransactionId: Long? = null,
    val matchStatus: String = "NONE",
    val suspectedDuplicate: Boolean = false,
    val rawJson: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
