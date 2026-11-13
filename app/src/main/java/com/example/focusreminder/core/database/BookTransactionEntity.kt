package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId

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
    /** 餐次标签：BREAKFAST/LUNCH/DINNER，可空。 */
    val mealTag: String? = null,
    val rawJson: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
) {
    companion object {
        const val MEAL_BREAKFAST = "BREAKFAST"
        const val MEAL_LUNCH = "LUNCH"
        const val MEAL_DINNER = "DINNER"

        /** 按时间推断餐次：6–10 早餐 / 11–14 午餐 / 17–20 晚餐，其余返回 null。 */
        fun mealTagFor(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
            val hour = Instant.ofEpochMilli(epochMillis).atZone(zone).hour
            return when (hour) {
                in 6..9 -> MEAL_BREAKFAST
                in 11..13 -> MEAL_LUNCH
                in 17..19 -> MEAL_DINNER
                else -> null
            }
        }

        fun mealLabel(tag: String?): String? = when (tag) {
            MEAL_BREAKFAST -> "早餐"
            MEAL_LUNCH -> "午餐"
            MEAL_DINNER -> "晚餐"
            else -> null
        }
    }
}
