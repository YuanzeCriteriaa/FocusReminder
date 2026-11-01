package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationRuleDao {

    @Query("SELECT * FROM notification_rule ORDER BY priority DESC, id ASC")
    fun observeAll(): Flow<List<NotificationRuleEntity>>

    @Query("SELECT * FROM notification_rule WHERE enabled = 1 ORDER BY priority DESC, id ASC")
    suspend fun loadEnabled(): List<NotificationRuleEntity>

    @Query("SELECT * FROM notification_rule ORDER BY priority DESC, id ASC")
    suspend fun loadAll(): List<NotificationRuleEntity>

    @Query("SELECT * FROM notification_rule WHERE id = :id")
    suspend fun findById(id: Long): NotificationRuleEntity?

    @Query("SELECT COUNT(*) FROM notification_rule")
    suspend fun count(): Int

    @Insert
    suspend fun insert(rule: NotificationRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<NotificationRuleEntity>)

    @Update
    suspend fun update(rule: NotificationRuleEntity)

    @Query("DELETE FROM notification_rule WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notification_rule")
    suspend fun deleteAll()
}

@Dao
interface PaymentDraftDao {

    @Query("SELECT * FROM payment_draft WHERE status = 'PENDING' ORDER BY createdAt DESC")
    fun observePending(): Flow<List<PaymentDraftEntity>>

    @Query("SELECT COUNT(*) FROM payment_draft WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM payment_draft WHERE id = :id")
    suspend fun findById(id: Long): PaymentDraftEntity?

    @Query("SELECT * FROM payment_draft WHERE status = 'PENDING' ORDER BY createdAt DESC")
    suspend fun loadPending(): List<PaymentDraftEntity>

    @Query("SELECT COUNT(*) FROM payment_draft WHERE status = 'PENDING'")
    suspend fun countPending(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(draft: PaymentDraftEntity): Long

    @Query("UPDATE payment_draft SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, updatedAt: Long)

    @Query(
        """
        UPDATE payment_draft
        SET typeHint = :typeHint,
            amountCents = :amountCents,
            merchant = :merchant,
            occurredAt = :occurredAt,
            accountType = :accountType,
            categoryName = :categoryName,
            note = :note,
            edited = 1,
            updatedAt = :updatedAt
        WHERE id = :id AND status = 'PENDING'
        """
    )
    suspend fun updateEditableFields(
        id: Long,
        typeHint: String,
        amountCents: Long,
        merchant: String,
        occurredAt: Long,
        accountType: String?,
        categoryName: String?,
        note: String?,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM payment_draft WHERE createdAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM payment_draft")
    suspend fun deleteAll()
}
