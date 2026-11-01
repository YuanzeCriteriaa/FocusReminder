package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_rule",
    indices = [
        Index("enabled"),
        Index("priority"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class NotificationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val packageName: String? = null,
    val senderKeyword: String? = null,
    val bodyKeyword: String? = null,
    val amountRegex: String? = null,
    val merchantRegex: String? = null,
    val typeHint: String = "AUTO",
    val accountType: String? = null,
    val categoryName: String? = null,
    val priority: Int = 0,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)

@Entity(
    tableName = "payment_draft",
    indices = [
        Index("createdAt"),
        Index("status"),
        Index(value = ["dedupKey"], unique = true)
    ]
)
data class PaymentDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ruleId: Long? = null,
    val packageName: String,
    val sender: String,
    val rawText: String,
    val typeHint: String,
    val amountCents: Long,
    val merchant: String,
    val occurredAt: Long,
    val accountType: String? = null,
    val categoryName: String? = null,
    val note: String? = null,
    val dedupKey: String,
    val status: String = "PENDING",
    val edited: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)
