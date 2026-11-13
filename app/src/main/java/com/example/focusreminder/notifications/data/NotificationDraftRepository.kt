package com.example.focusreminder.notifications.data

import android.content.Context
import android.content.SharedPreferences
import com.example.focusreminder.bookkeeping.importing.BillParser
import com.example.focusreminder.bookkeeping.importing.CategoryGuesser
import com.example.focusreminder.core.database.BookAccountDao
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryDao
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionDao
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.FocusBookDatabase
import com.example.focusreminder.core.database.NotificationRuleDao
import com.example.focusreminder.core.database.NotificationRuleEntity
import com.example.focusreminder.core.database.PaymentDraftDao
import com.example.focusreminder.core.database.PaymentDraftEntity
import androidx.room.withTransaction
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class BulkConfirmResult(
    val confirmed: Int,
    val skippedEdited: Int
)

class NotificationDraftRepository(
    context: Context,
    private val database: FocusBookDatabase,
    private val ruleDao: NotificationRuleDao,
    private val draftDao: PaymentDraftDao,
    private val transactionDao: BookTransactionDao,
    private val accountDao: BookAccountDao,
    private val categoryDao: BookCategoryDao
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    val pendingDrafts: Flow<List<PaymentDraftEntity>> = draftDao.observePending()
    val pendingCount: Flow<Int> = draftDao.observePendingCount()
    val rules: Flow<List<NotificationRuleEntity>> = ruleDao.observeAll()

    suspend fun saveRule(rule: NotificationRuleEntity): Long {
        return if (rule.id == 0L) {
            ruleDao.insert(rule.copy(createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))
        } else {
            val existing = ruleDao.findById(rule.id) ?: return -1L
            ruleDao.update(
                rule.copy(
                    createdAt = existing.createdAt,
                    updatedAt = System.currentTimeMillis(),
                    syncId = existing.syncId,
                    builtIn = existing.builtIn
                )
            )
            rule.id
        }
    }

    suspend fun deleteRule(id: Long) {
        val rule = ruleDao.findById(id) ?: return
        if (!rule.builtIn) ruleDao.deleteById(id)
    }

    suspend fun setRuleEnabled(id: Long, enabled: Boolean) {
        val rule = ruleDao.findById(id) ?: return
        ruleDao.update(rule.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    fun isCaptureEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setCaptureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    suspend fun ensureSeeded() {
        cleanup()
        if (ruleDao.count() > 0) return
        val now = System.currentTimeMillis()
        val rules = listOf(
            builtIn(
                name = "Campus Services 消费",
                senderKeyword = "Campus Services",
                bodyKeyword = "消费",
                amountRegex = "([0-9]+(?:\\.[0-9]{1,2})?)\\s*元",
                typeHint = "EXPENSE",
                accountType = "CAMPUS_CARD",
                priority = 150,
                now = now
            ),
            builtIn(
                name = "微信退款",
                packageName = WECHAT_PACKAGE,
                bodyKeyword = "退款",
                typeHint = "REFUND",
                accountType = "WECHAT",
                priority = 130,
                now = now
            ),
            builtIn(
                name = "支付宝退款",
                packageName = ALIPAY_PACKAGE,
                bodyKeyword = "退款",
                typeHint = "REFUND",
                accountType = "ALIPAY",
                priority = 130,
                now = now
            ),
            builtIn(
                name = "微信收款",
                packageName = WECHAT_PACKAGE,
                bodyKeyword = "收款",
                typeHint = "INCOME",
                accountType = "WECHAT",
                priority = 120,
                now = now
            ),
            builtIn(
                name = "微信到账",
                packageName = WECHAT_PACKAGE,
                bodyKeyword = "到账",
                typeHint = "INCOME",
                accountType = "WECHAT",
                priority = 115,
                now = now
            ),
            builtIn(
                name = "微信支付",
                packageName = WECHAT_PACKAGE,
                bodyKeyword = "支付",
                typeHint = "AUTO",
                accountType = "WECHAT",
                priority = 100,
                now = now
            ),
            builtIn(
                name = "支付宝支付",
                packageName = ALIPAY_PACKAGE,
                bodyKeyword = "支付",
                typeHint = "AUTO",
                accountType = "ALIPAY",
                priority = 100,
                now = now
            )
        )
        ruleDao.insertAll(rules)
    }

    suspend fun matchAndCreateDraft(
        packageName: String,
        title: String,
        text: String,
        postedAt: Long,
        bypassEnabled: Boolean = false
    ): Long? {
        if (!bypassEnabled && !isCaptureEnabled()) return null
        if (packageName !in SUPPORTED_PACKAGES) return null
        val combined = listOf(title, text).filter { it.isNotBlank() }.joinToString(" ")
        if (combined.isBlank()) return null

        val rule = ruleDao.loadEnabled().firstOrNull { matches(it, packageName, title, combined) }
            ?: return null
        val amountCents = parseAmount(rule, combined) ?: return null
        val typeHint = resolveType(rule.typeHint, combined)
        val merchant = parseMerchant(rule, title, combined)
        val accountType = rule.accountType
            ?: if (packageName == WECHAT_PACKAGE) "WECHAT" else "ALIPAY"
        val categoryName = rule.categoryName ?: suggestCategory(typeHint, merchant)
        val bucket = postedAt / 120_000L
        val dedupKey = "NOTIFY:$packageName:$bucket:" + sha256(
            "$amountCents|$typeHint|$merchant"
        )
        val now = System.currentTimeMillis()
        val draft = PaymentDraftEntity(
            ruleId = rule.id,
            packageName = packageName,
            sender = title.take(120),
            rawText = combined.take(600),
            typeHint = typeHint,
            amountCents = amountCents,
            merchant = merchant,
            occurredAt = postedAt,
            accountType = accountType,
            categoryName = categoryName,
            dedupKey = dedupKey,
            status = "PENDING",
            createdAt = now,
            updatedAt = now
        )
        val id = draftDao.insertIgnore(draft)
        return id.takeIf { it > 0L }
    }

    suspend fun confirmDraft(id: Long): String? {
        val draft = draftDao.findById(id) ?: return null
        if (draft.status != "PENDING") return null
        return database.withTransaction {
            confirmDraftLocked(draft)
        }
    }

    /** 事务内确认：账户/分类表只加载一次供全批复用，避免 confirmAll 每条 4+ 次往返。 */
    private suspend fun confirmDraftLocked(draft: PaymentDraftEntity): String? {
        if (draft.status != "PENDING") return null
        val type = when (draft.typeHint) {
            "INCOME", "REFUND" -> "INCOME"
            else -> "EXPENSE"
        }
        val accounts = accountDao.loadAll().filter { !it.archived }
        val account = accounts.firstOrNull { it.type == draft.accountType }
            ?: accounts.firstOrNull()
        val categories = categoryDao.loadAll().filter { !it.archived }
        val kind = if (type == "INCOME") "INCOME" else "EXPENSE"
        val category = draft.categoryName?.let { name ->
            categories.firstOrNull { it.kind == kind && it.name == name }
        }
        val similar = transactionDao.findSimilarTransaction(
            type = type,
            amountCents = draft.amountCents,
            merchant = draft.merchant,
            occurredAt = draft.occurredAt,
            // 5 分钟内视为同一笔（同笔通知重发）；更早的同金额同商户（如同日同价地铁两笔）
            // 照常入账，仅标记疑似重复。
            windowMillis = DUPLICATE_WINDOW_MILLIS
        )
        val suspected = similar == null && transactionDao.findSimilarTransaction(
            type = type,
            amountCents = draft.amountCents,
            merchant = draft.merchant,
            occurredAt = draft.occurredAt,
            windowMillis = SUSPECTED_WINDOW_MILLIS
        ) != null
        val now = System.currentTimeMillis()
        if (similar == null) {
            transactionDao.insert(
                BookTransactionEntity(
                    type = type,
                    amountCents = draft.amountCents,
                    occurredAt = draft.occurredAt,
                    accountId = account?.id,
                    categoryId = category?.id,
                    merchant = draft.merchant,
                    description = if (draft.typeHint == "REFUND") "通知退款" else null,
                    note = draft.note?.takeIf { it.isNotBlank() } ?: "来自通知草稿",
                    source = "NOTIFY",
                    dedupKey = "NOTIFY:${draft.dedupKey}",
                    matchStatus = "NONE",
                    suspectedDuplicate = suspected,
                    mealTag = if (type == "EXPENSE") {
                        BookTransactionEntity.mealTagFor(draft.occurredAt)
                    } else {
                        null
                    },
                    createdAt = now,
                    updatedAt = now,
                    syncId = UUID.randomUUID().toString()
                )
            )
        }
        draftDao.setStatus(draft.id, "CONFIRMED", now)
        return if (similar != null) "已确认：发现相同流水，未重复记账" else "已记账"
    }

    suspend fun updateDraft(
        id: Long,
        typeHint: String,
        amountCents: Long,
        merchant: String,
        occurredAt: Long,
        accountType: String?,
        categoryName: String?,
        note: String?
    ): Boolean {
        val draft = draftDao.findById(id) ?: return false
        if (draft.status != "PENDING") return false
        val changed = draft.typeHint != typeHint ||
            draft.amountCents != amountCents ||
            draft.merchant != merchant ||
            draft.occurredAt != occurredAt ||
            draft.accountType != accountType ||
            draft.categoryName != categoryName ||
            draft.note != note
        if (!changed) return true

        return draftDao.updateEditableFields(
            id = id,
            typeHint = typeHint,
            amountCents = amountCents,
            merchant = merchant,
            occurredAt = occurredAt,
            accountType = accountType,
            categoryName = categoryName,
            note = note,
            updatedAt = System.currentTimeMillis()
        ) > 0
    }

    suspend fun ignoreDraft(id: Long) {
        draftDao.setStatus(id, "IGNORED", System.currentTimeMillis())
    }

    suspend fun confirmAll(): BulkConfirmResult {
        val pending = draftDao.loadPending()
        return database.withTransaction {
            var confirmed = 0
            var skippedEdited = 0
            pending.forEach { draft ->
                if (draft.edited) {
                    skippedEdited++
                } else if (confirmDraftLocked(draft) != null) {
                    confirmed++
                }
            }
            BulkConfirmResult(confirmed, skippedEdited)
        }
    }

    suspend fun ignoreAll(): Int {
        val pending = draftDao.loadPending()
        database.withTransaction {
            pending.forEach { ignoreDraft(it.id) }
        }
        return pending.size
    }

    suspend fun cleanup() {
        draftDao.deleteOlderThan(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
    }

    private fun matches(
        rule: NotificationRuleEntity,
        packageName: String,
        title: String,
        combined: String
    ): Boolean {
        if (!rule.packageName.isNullOrBlank() && rule.packageName != packageName) return false
        if (!rule.senderKeyword.isNullOrBlank() &&
            !title.contains(rule.senderKeyword, ignoreCase = true)
        ) {
            return false
        }
        if (!rule.bodyKeyword.isNullOrBlank() &&
            !combined.contains(rule.bodyKeyword, ignoreCase = true)
        ) {
            return false
        }
        return true
    }

    private fun parseAmount(rule: NotificationRuleEntity, text: String): Long? {
        val custom = rule.amountRegex?.takeIf { it.isNotBlank() }?.let { pattern ->
            runCatching { Regex(pattern).find(text)?.groupValues?.getOrNull(1) }.getOrNull()
        }
        if (custom != null) {
            BillParser.parseAmountCents(custom)?.let { if (it > 0) return it }
        }
        DEFAULT_AMOUNT_REGEXES.forEach { regex ->
            val value = regex.find(text)?.groupValues?.getOrNull(1) ?: return@forEach
            BillParser.parseAmountCents(value)?.let { if (it > 0) return it }
        }
        return null
    }

    private fun parseMerchant(
        rule: NotificationRuleEntity,
        title: String,
        text: String
    ): String {
        val fromRule = rule.merchantRegex?.takeIf { it.isNotBlank() }?.let { pattern ->
            runCatching {
                Regex(pattern).find(text)?.let { match ->
                    match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
                        ?: match.value.takeIf { it.isNotBlank() }
                }
            }.getOrNull()
        }
        if (!fromRule.isNullOrBlank()) return fromRule.trim().take(80)
        DEFAULT_MERCHANT_REGEXES.forEach { regex ->
            val value = regex.find(text)?.groupValues?.getOrNull(1)
            if (!value.isNullOrBlank()) return value.trim().take(80)
        }
        return title.trim().take(80).ifBlank { "通知商户" }
    }

    private fun resolveType(typeHint: String, text: String): String {
        if (typeHint != "AUTO") return typeHint
        return when {
            text.contains("退款") || text.contains("退回") -> "REFUND"
            text.contains("收款") || text.contains("到账") || text.contains("收入") -> "INCOME"
            text.contains("转账") -> "TRANSFER"
            else -> "EXPENSE"
        }
    }

    private fun suggestCategory(type: String, merchant: String): String? =
        if (type == "REFUND") {
            "退款"
        } else {
            CategoryGuesser.guess(
                type = if (type == "INCOME") "INCOME" else "EXPENSE",
                merchant = merchant,
                description = null,
                typeName = "",
                isRefund = false
            )
        }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun builtIn(
        name: String,
        packageName: String? = null,
        senderKeyword: String? = null,
        bodyKeyword: String? = null,
        amountRegex: String? = null,
        merchantRegex: String? = null,
        typeHint: String,
        accountType: String?,
        priority: Int,
        now: Long
    ) = NotificationRuleEntity(
        name = name,
        packageName = packageName,
        senderKeyword = senderKeyword,
        bodyKeyword = bodyKeyword,
        amountRegex = amountRegex,
        merchantRegex = merchantRegex,
        typeHint = typeHint,
        accountType = accountType,
        priority = priority,
        enabled = true,
        builtIn = true,
        createdAt = now,
        updatedAt = now,
        syncId = UUID.randomUUID().toString()
    )

    companion object {
        const val WECHAT_PACKAGE = "com.tencent.mm"
        const val ALIPAY_PACKAGE = "com.eg.android.AlipayGphone"
        val SUPPORTED_PACKAGES = setOf(WECHAT_PACKAGE, ALIPAY_PACKAGE)

        /** 5 分钟内同类型+同金额+同商户视为同一笔，确认时跳过。 */
        private const val DUPLICATE_WINDOW_MILLIS = 5L * 60 * 1000

        /** 5 分钟外但 24 小时内的相似流水照常入账，仅标记疑似重复。 */
        private const val SUSPECTED_WINDOW_MILLIS = 24L * 60 * 60 * 1000

        private const val PREFS_NAME = "focusbook_prefs"
        private const val KEY_ENABLED = "notification_draft_enabled"

        private val DEFAULT_AMOUNT_REGEXES = listOf(
            Regex("(?:¥|￥)\\s*([0-9]+(?:[.,][0-9]{1,2})?)"),
            Regex("([0-9]+(?:[.,][0-9]{1,2})?)\\s*元"),
            Regex("(?:支付|付款|消费|收款|到账|退款)[^0-9]{0,8}([0-9]+(?:[.,][0-9]{1,2})?)")
        )

        private val DEFAULT_MERCHANT_REGEXES = listOf(
            Regex("向(.+?)(?:付款|转账|支付)"),
            Regex("(?:商户|商家)[:：]\\s*(.+)"),
            Regex("在(.+?)(?:消费|支付|付款)")
        )

        fun draftNotificationId(draftId: Long): Int {
            val offset = ((draftId % 900L) + 900L) % 900L
            return com.example.focusreminder.core.notification.NotificationIds.BOOK_DRAFT +
                offset.toInt()
        }
    }
}
