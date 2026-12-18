package com.example.focusreminder.ai

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import com.example.focusreminder.bookkeeping.data.BookkeepingRepository
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.IcsRepository
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.BookTransactionEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.todo.data.TodoRepository
import com.google.gson.Gson
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 精确闹钟权限检测函数（Android 12+ 校验 canScheduleExactAlarms，低版本恒为 true）。
 */
fun canScheduleExactAlarmsCompat(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
    return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
}

private fun epochMillisToIsoDate(epochMillis: Long, zoneId: ZoneId): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .toLocalDate()
        .format(DateTimeFormatter.ISO_LOCAL_DATE)

private fun epochMillisToClock(epochMillis: Long, zoneId: ZoneId): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .format(DateTimeFormatter.ofPattern("HH:mm"))

private const val PAST_TIME_GRACE_MILLIS = 60_000L

private fun yuanToCents(amountYuan: Double): Long =
    BigDecimal.valueOf(amountYuan)
        .multiply(BigDecimal(100))
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()

// =====================================================================
// 1. 记账模块 Handler（type = "ledger"）
// =====================================================================

private data class LedgerRollbackSnapshot(
    val id: Long,
    val type: String,
    val amountCents: Long,
    val occurredAt: Long,
    val accountId: Long?,
    val toAccountId: Long?,
    val categoryId: Long?,
    val merchant: String,
    val note: String?,
    val mealTag: String?
)

class LedgerProposalHandler(
    private val loadAccounts: suspend () -> List<BookAccountEntity>,
    private val loadCategories: suspend () -> List<BookCategoryEntity>,
    private val findTransaction: suspend (Long) -> BookTransactionEntity?,
    private val addTransaction: suspend (
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?,
        mealTag: String?
    ) -> Long,
    private val updateTransaction: suspend (
        id: Long,
        type: String,
        amountCents: Long,
        occurredAt: Long,
        accountId: Long?,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String?,
        mealTag: String?
    ) -> Boolean,
    private val deleteTransaction: suspend (Long) -> Unit,
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : ProposalHandler {

    private val gson = Gson()

    override val canonicalType: String = ProposalItem.TYPE_LEDGER
    override val supportedTypes: Set<String> =
        setOf("ledger", "transaction", "expense", "income", "bill")

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        val cents = resolveAmountCents(item)
        if (item.isUpdate) {
            val targetId = item.targetId
            if (targetId == null || targetId <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "缺少要修改的账单 ID",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            } else if (findTransaction(targetId) == null) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "未找到账单 #$targetId，可能已被删除",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
            if (cents != null && cents <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "修改金额必须大于 0",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        } else {
            if (cents == null || cents <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "缺少有效的记账金额",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        }

        return ProposalValidationResult(
            proposalId = item.id,
            warnings = warnings,
            canCommit = canCommit
        )
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        return if (item.isUpdate) {
            commitUpdate(item)
        } else {
            commitCreate(item, nowMillis)
        }
    }

    private suspend fun commitCreate(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val cents = resolveAmountCents(item)
            ?.takeIf { it > 0L }
            ?: throw IllegalArgumentException("记账金额必须大于 0")

        val rawTxType = item.payloadString("txType", "tx_type") ?: item.type
        val txType = if (rawTxType.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"

        val accounts = loadAccounts().filter { !it.archived }
        val accountName = item.payloadString("accountName", "account_name", "account")
        val matchedAccount = accounts.firstOrNull {
            !accountName.isNullOrBlank() && it.name.equals(accountName, ignoreCase = true)
        } ?: accounts.firstOrNull()

        val categories = loadCategories().filter { !it.archived }
        val categoryName = item.payloadString("categoryName", "category_name", "category")
        val matchedCategory = categories.firstOrNull {
            !categoryName.isNullOrBlank() &&
                it.kind.equals(txType, ignoreCase = true) &&
                it.name.equals(categoryName, ignoreCase = true)
        } ?: categories.firstOrNull {
            !categoryName.isNullOrBlank() && it.name.equals(categoryName, ignoreCase = true)
        } ?: categories.firstOrNull { it.kind.equals(txType, ignoreCase = true) }
            ?: categories.firstOrNull()

        val occurredAt = item.payloadEpochMillis(
            zoneId, "occurredAt", "occurred_at", "startAt", "start_at", "startMillis", "start_millis"
        ) ?: nowMillis
        val merchant = (item.payloadString("merchant") ?: item.title).trim()
        val note = item.payloadString("note", "notes", "remark")?.trim()
        val rawMealTag = item.payloadString("mealTag", "meal_tag")?.uppercase()
        val mealTag = if (txType == "EXPENSE") {
            rawMealTag?.takeIf {
                it in setOf(
                    BookTransactionEntity.MEAL_BREAKFAST,
                    BookTransactionEntity.MEAL_LUNCH,
                    BookTransactionEntity.MEAL_DINNER
                )
            } ?: BookTransactionEntity.mealTagFor(occurredAt, zoneId)
        } else {
            null
        }

        val id = addTransaction(
            txType,
            cents,
            occurredAt,
            matchedAccount?.id,
            matchedCategory?.id,
            merchant,
            note,
            mealTag
        )
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = id,
            moduleRoute = AiContextTab.BOOKKEEPING.route,
            targetDateIso = epochMillisToIsoDate(occurredAt, zoneId)
        )
    }

    private suspend fun commitUpdate(item: ProposalItem): CommittedProposalRef {
        val targetId = item.targetId ?: throw IllegalArgumentException("缺少要修改的账单 ID")
        val existing = findTransaction(targetId)
            ?: throw IllegalArgumentException("未找到账单 #$targetId")

        val snapshot = LedgerRollbackSnapshot(
            id = existing.id,
            type = existing.type,
            amountCents = existing.amountCents,
            occurredAt = existing.occurredAt,
            accountId = existing.accountId,
            toAccountId = existing.toAccountId,
            categoryId = existing.categoryId,
            merchant = existing.merchant,
            note = existing.note,
            mealTag = existing.mealTag
        )

        val newType = item.payloadString("txType", "tx_type")?.uppercase()?.takeIf {
            it in setOf("EXPENSE", "INCOME", "TRANSFER")
        } ?: existing.type

        val newCents = resolveAmountCents(item)?.takeIf { it > 0L } ?: existing.amountCents
        val newOccurredAt = item.payloadEpochMillis(
            zoneId, "occurredAt", "occurred_at", "startAt", "start_at", "startMillis", "start_millis"
        ) ?: existing.occurredAt
        val newMerchant = item.payloadString("merchant")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: item.title.takeIf { it.isNotBlank() }
            ?: existing.merchant
        val newNote = item.payloadString("note", "notes", "remark") ?: existing.note

        val accounts = loadAccounts()
        val newAccountId = item.payloadString("accountName", "account_name", "account")?.let { name ->
            accounts.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
        } ?: existing.accountId

        val categories = loadCategories()
        val newCategoryId = item.payloadString("categoryName", "category_name", "category")?.let { name ->
            categories.firstOrNull {
                it.kind.equals(newType, ignoreCase = true) && it.name.equals(name, ignoreCase = true)
            }?.id ?: categories.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
        } ?: existing.categoryId

        val newMealTag = if (newType == "EXPENSE") {
            item.payloadString("mealTag", "meal_tag")?.uppercase() ?: existing.mealTag
        } else {
            null
        }

        val ok = updateTransaction(
            targetId,
            newType,
            newCents,
            newOccurredAt,
            newAccountId,
            existing.toAccountId,
            newCategoryId,
            newMerchant,
            newNote,
            newMealTag
        )
        if (!ok) {
            throw IllegalStateException("更新账单 #$targetId 失败")
        }

        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_UPDATE,
            businessId = targetId,
            moduleRoute = AiContextTab.BOOKKEEPING.route,
            targetDateIso = epochMillisToIsoDate(newOccurredAt, zoneId),
            previousSnapshotJson = gson.toJson(snapshot)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        if (ref.action.equals(ProposalItem.ACTION_UPDATE, ignoreCase = true)) {
            val snapJson = ref.previousSnapshotJson
                ?: throw IllegalStateException("缺少账单 #${ref.businessId} 的回滚快照")
            val snap = gson.fromJson(snapJson, LedgerRollbackSnapshot::class.java)
            updateTransaction(
                snap.id,
                snap.type,
                snap.amountCents,
                snap.occurredAt,
                snap.accountId,
                snap.toAccountId,
                snap.categoryId,
                snap.merchant,
                snap.note,
                snap.mealTag
            )
        } else {
            deleteTransaction(ref.businessId)
        }
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(
            route = AiContextTab.BOOKKEEPING.route,
            dateIso = ref.targetDateIso,
            label = "去查看"
        )

    private fun resolveAmountCents(item: ProposalItem): Long? {
        val explicitCents = item.payloadLong("amountCents", "amount_cents")
        if (explicitCents != null) return explicitCents
        val amountYuan = item.payloadDouble("amount", "price", "value") ?: return null
        return runCatching { yuanToCents(amountYuan) }.getOrNull()
    }

    companion object {
        fun fromRepository(
            bookkeepingRepository: BookkeepingRepository,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): LedgerProposalHandler = LedgerProposalHandler(
            loadAccounts = { bookkeepingRepository.loadAccounts() },
            loadCategories = { bookkeepingRepository.loadCategories() },
            findTransaction = { id -> bookkeepingRepository.findTransaction(id) },
            addTransaction = { type, amountCents, occurredAt, accountId, categoryId, merchant, note, mealTag ->
                bookkeepingRepository.addManualTransaction(
                    type = type,
                    amountCents = amountCents,
                    occurredAt = occurredAt,
                    accountId = accountId,
                    categoryId = categoryId,
                    merchant = merchant,
                    note = note,
                    mealTag = mealTag
                )
            },
            updateTransaction = { id, type, amountCents, occurredAt, accountId, toAccountId, categoryId, merchant, note, mealTag ->
                bookkeepingRepository.updateTransaction(
                    id = id,
                    type = type,
                    amountCents = amountCents,
                    occurredAt = occurredAt,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    categoryId = categoryId,
                    merchant = merchant,
                    note = note,
                    mealTag = mealTag
                )
            },
            deleteTransaction = { id -> bookkeepingRepository.deleteTransaction(id) },
            zoneId = zoneId
        )
    }
}

// =====================================================================
// 2. 日程模块 Handler（type = "schedule"）
// =====================================================================

private data class ScheduleRollbackSnapshot(
    val id: Long,
    val title: String,
    val allDay: Boolean,
    val startAt: Long,
    val endAt: Long,
    val location: String,
    val notes: String,
    val categoryId: Long?,
    val reminderOffsetMinutes: Int?,
    val strongReminderEnabled: Boolean,
    val strongReminderColor: String?
)

class ScheduleProposalHandler(
    private val loadEvent: suspend (Long) -> CalendarEventEntity?,
    private val loadAllEvents: suspend () -> List<CalendarEventEntity>,
    private val loadReminderOffset: suspend (Long) -> Int?,
    private val saveEvent: suspend (CalendarEventInput) -> Long,
    private val deleteEvent: suspend (Long) -> Unit,
    private val findIcsConflictTitles: suspend (startAt: Long, endAt: Long) -> List<String>,
    private val canScheduleExactAlarms: () -> Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : ProposalHandler {

    private val gson = Gson()

    override val canonicalType: String = ProposalItem.TYPE_SCHEDULE
    override val supportedTypes: Set<String> =
        setOf("schedule", "calendar_event", "event", "calendar")

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        val existing = if (item.isUpdate) {
            val id = item.targetId
            if (id == null || id <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "缺少要修改的日程 ID",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
                null
            } else {
                loadEvent(id).also {
                    if (it == null) {
                        warnings += ProposalWarning(
                            code = ProposalWarning.CODE_INVALID_FIELD,
                            message = "未找到日程 #$id，可能已被删除",
                            severity = ProposalWarningSeverity.ERROR
                        )
                        canCommit = false
                    }
                }
            }
        } else {
            null
        }

        val title = (item.payloadString("title", "name") ?: item.title).trim()
        if (!item.isUpdate && title.isEmpty()) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "缺少日程标题",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        val allDay = item.payloadBoolean("allDay", "all_day") ?: existing?.allDay ?: false
        val now = clock()
        val startAt = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis", "startTime"
        ) ?: existing?.startAt ?: now
        val rawEndAt = item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis", "endTime"
        )
        val endAt = rawEndAt
            ?: existing?.endAt?.takeIf { it > startAt }
            ?: (startAt + DEFAULT_DURATION_MILLIS)

        if (rawEndAt != null && rawEndAt <= startAt && !allDay) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "结束时间必须晚于开始时间",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        // 13A 本地校验 0：已过期时段提示（避免模型误排到当前时间之前）
        if (!allDay && endAt > startAt) {
            if (endAt <= now) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_PAST_TIME,
                    message = "时段已过（结束于 ${epochMillisToClock(endAt, zoneId)}），请确认是否顺延",
                    severity = ProposalWarningSeverity.WARNING
                )
            } else if (startAt < now - PAST_TIME_GRACE_MILLIS) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_PAST_TIME,
                    message = "开始时间已过（${epochMillisToClock(startAt, zoneId)}），请确认是否调整",
                    severity = ProposalWarningSeverity.WARNING
                )
            }
        }

        // 13A 本地校验 1：日程撞车检测（同时检查 ICS 课表与自建日程）
        if (!allDay && endAt > startAt) {
            val conflictTitles = linkedSetOf<String>()
            runCatching { findIcsConflictTitles(startAt, endAt) }
                .getOrDefault(emptyList())
                .filter { it.isNotBlank() }
                .forEach { conflictTitles += it }

            runCatching { loadAllEvents() }
                .getOrDefault(emptyList())
                .filter { ev ->
                    ev.enabled &&
                        !ev.allDay &&
                        ev.id != item.targetId &&
                        ev.startAt < endAt &&
                        ev.endAt > startAt
                }
                .forEach { ev -> conflictTitles += ev.title }

            if (conflictTitles.isNotEmpty()) {
                val preview = conflictTitles.take(2).joinToString("、")
                val suffix = if (conflictTitles.size > 2) " 等 ${conflictTitles.size} 项" else ""
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_SCHEDULE_CONFLICT,
                    message = "与「$preview」$suffix 时间冲突",
                    severity = ProposalWarningSeverity.WARNING
                )
            }
        }

        // 13A 本地校验 2：精确闹钟权限检测（设了提醒或强提醒时）
        val reminderOffset = item.payloadInt("reminderOffsetMinutes", "reminder_offset_minutes")
            ?: if (existing != null) loadReminderOffset(existing.id) else null
        val strongEnabled = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled")
            ?: existing?.strongReminderEnabled
            ?: false
        if ((reminderOffset != null || strongEnabled) && !canScheduleExactAlarms()) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_EXACT_ALARM_DENIED,
                message = "未开启精确闹钟权限，日程提醒可能延迟",
                severity = ProposalWarningSeverity.WARNING
            )
        }

        return ProposalValidationResult(
            proposalId = item.id,
            warnings = warnings,
            canCommit = canCommit
        )
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        return if (item.isUpdate) {
            commitUpdate(item)
        } else {
            commitCreate(item, nowMillis)
        }
    }

    private suspend fun commitCreate(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val title = (item.payloadString("title", "name") ?: item.title).trim()
        if (title.isEmpty()) throw IllegalArgumentException("缺少日程标题")

        val allDay = item.payloadBoolean("allDay", "all_day") ?: false
        val startAt = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis", "startTime"
        ) ?: nowMillis
        val endAt = (item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis", "endTime"
        ) ?: (startAt + DEFAULT_DURATION_MILLIS))
            .coerceAtLeast(startAt + MIN_DURATION_MILLIS)
        val location = item.payloadString("location").orEmpty()
        val notes = item.payloadString("notes", "note", "remark").orEmpty()
        val reminderOffset = item.payloadInt("reminderOffsetMinutes", "reminder_offset_minutes")
        val strongEnabled = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled")
        val strongColor = item.payloadString("strongReminderColor", "strong_reminder_color")

        val id = saveEvent(
            CalendarEventInput(
                title = title,
                allDay = allDay,
                startAt = startAt,
                endAt = endAt,
                location = location,
                notes = notes,
                categoryId = null,
                reminderOffsetMinutes = reminderOffset,
                strongReminderEnabled = strongEnabled,
                strongReminderColor = strongColor
            )
        )
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = id,
            moduleRoute = AiContextTab.CALENDAR.route,
            targetDateIso = epochMillisToIsoDate(startAt, zoneId)
        )
    }

    private suspend fun commitUpdate(item: ProposalItem): CommittedProposalRef {
        val targetId = item.targetId ?: throw IllegalArgumentException("缺少要修改的日程 ID")
        val existing = loadEvent(targetId)
            ?: throw IllegalArgumentException("未找到日程 #$targetId")
        val existingOffset = loadReminderOffset(targetId)

        val snapshot = ScheduleRollbackSnapshot(
            id = existing.id,
            title = existing.title,
            allDay = existing.allDay,
            startAt = existing.startAt,
            endAt = existing.endAt,
            location = existing.location.orEmpty(),
            notes = existing.notes.orEmpty(),
            categoryId = existing.categoryId,
            reminderOffsetMinutes = existingOffset,
            strongReminderEnabled = existing.strongReminderEnabled,
            strongReminderColor = existing.strongReminderColor
        )

        val newTitle = (item.payloadString("title", "name") ?: item.title).trim()
            .ifEmpty { existing.title }
        val newAllDay = item.payloadBoolean("allDay", "all_day") ?: existing.allDay
        val newStart = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis", "startTime"
        ) ?: existing.startAt
        val newEnd = (item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis", "endTime"
        ) ?: existing.endAt)
            .coerceAtLeast(newStart + MIN_DURATION_MILLIS)
        val newLocation = item.payloadString("location") ?: existing.location.orEmpty()
        val newNotes = item.payloadString("notes", "note", "remark") ?: existing.notes.orEmpty()
        val newReminderOffset = if (item.payload.has("reminderOffsetMinutes") || item.payload.has("reminder_offset_minutes")) {
            item.payloadInt("reminderOffsetMinutes", "reminder_offset_minutes")
        } else {
            existingOffset
        }
        val newStrongEnabled = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled")
            ?: existing.strongReminderEnabled
        val newStrongColor = item.payloadString("strongReminderColor", "strong_reminder_color")
            ?: existing.strongReminderColor

        saveEvent(
            CalendarEventInput(
                id = existing.id,
                title = newTitle,
                allDay = newAllDay,
                startAt = newStart,
                endAt = newEnd,
                location = newLocation,
                notes = newNotes,
                categoryId = existing.categoryId,
                reminderOffsetMinutes = newReminderOffset,
                strongReminderEnabled = newStrongEnabled,
                strongReminderColor = newStrongColor
            )
        )

        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_UPDATE,
            businessId = existing.id,
            moduleRoute = AiContextTab.CALENDAR.route,
            targetDateIso = epochMillisToIsoDate(newStart, zoneId),
            previousSnapshotJson = gson.toJson(snapshot)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        if (ref.action.equals(ProposalItem.ACTION_UPDATE, ignoreCase = true)) {
            val snapJson = ref.previousSnapshotJson
                ?: throw IllegalStateException("缺少日程 #${ref.businessId} 的回滚快照")
            val snap = gson.fromJson(snapJson, ScheduleRollbackSnapshot::class.java)
            saveEvent(
                CalendarEventInput(
                    id = snap.id,
                    title = snap.title,
                    allDay = snap.allDay,
                    startAt = snap.startAt,
                    endAt = snap.endAt,
                    location = snap.location,
                    notes = snap.notes,
                    categoryId = snap.categoryId,
                    reminderOffsetMinutes = snap.reminderOffsetMinutes,
                    strongReminderEnabled = snap.strongReminderEnabled,
                    strongReminderColor = snap.strongReminderColor ?: ""
                )
            )
        } else {
            deleteEvent(ref.businessId)
        }
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(
            route = AiContextTab.CALENDAR.route,
            dateIso = ref.targetDateIso,
            label = "去查看"
        )

    companion object {
        private const val DEFAULT_DURATION_MILLIS = 60L * 60L * 1000L
        private const val MIN_DURATION_MILLIS = 15L * 60L * 1000L

        fun fromRepositories(
            context: Context,
            calendarRepository: CalendarRepository,
            icsRepository: IcsRepository,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ScheduleProposalHandler = ScheduleProposalHandler(
            loadEvent = { id -> calendarRepository.loadEvent(id) },
            loadAllEvents = { calendarRepository.allEvents() },
            loadReminderOffset = { id ->
                calendarRepository.reminderOffset(CalendarRepository.ITEM_EVENT, id)
            },
            saveEvent = { input -> calendarRepository.saveEvent(input) },
            deleteEvent = { id -> calendarRepository.deleteEvent(id) },
            findIcsConflictTitles = { startAt, endAt ->
                icsRepository.findConflicts(startAt, endAt).map { it.title }
            },
            canScheduleExactAlarms = { canScheduleExactAlarmsCompat(context) },
            zoneId = zoneId
        )
    }
}

// =====================================================================
// 3. 待办模块 Handler（type = "todo"）
// =====================================================================

class TodoProposalHandler(
    private val findTodo: suspend (Long) -> TodoEntity?,
    private val saveTodo: suspend (TodoEntity) -> Long,
    private val deleteTodo: suspend (Long) -> Unit,
    private val canScheduleExactAlarms: () -> Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : ProposalHandler {

    private val gson = Gson()

    override val canonicalType: String = ProposalItem.TYPE_TODO
    override val supportedTypes: Set<String> = setOf("todo", "task")

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        val existing = if (item.isUpdate) {
            val id = item.targetId
            if (id == null || id <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "缺少要修改的待办 ID",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
                null
            } else {
                findTodo(id).also {
                    if (it == null) {
                        warnings += ProposalWarning(
                            code = ProposalWarning.CODE_INVALID_FIELD,
                            message = "未找到待办 #$id，可能已被删除",
                            severity = ProposalWarningSeverity.ERROR
                        )
                        canCommit = false
                    }
                }
            }
        } else {
            null
        }

        val title = (item.payloadString("title", "name") ?: item.title).trim()
        if (!item.isUpdate && title.isEmpty()) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "缺少待办标题",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        val strategy = resolveStrategy(item, existing)
        val now = clock()
        val startAt = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis"
        ) ?: existing?.startAt ?: now
        val endAt = item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis"
        ) ?: existing?.endAt

        if (strategy == TodoEntity.STRATEGY_WINDOW && endAt != null && endAt <= startAt) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "窗口待办结束时间必须晚于开始时间",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        // 13A 本地校验：检查待办时间是否已过期（已过期不会触发通知）
        if (strategy == TodoEntity.STRATEGY_WINDOW && endAt != null && endAt <= now) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_PAST_TIME,
                message = "时间段已结束（${epochMillisToClock(endAt, zoneId)}），写入后不会触发提醒",
                severity = ProposalWarningSeverity.WARNING
            )
        } else if (strategy == TodoEntity.STRATEGY_TIME_POINT && startAt < now - PAST_TIME_GRACE_MILLIS) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_PAST_TIME,
                message = "提醒时间已过（${epochMillisToClock(startAt, zoneId)}），写入后不会触发提醒",
                severity = ProposalWarningSeverity.WARNING
            )
        }

        // 13A 本地校验：待办都会排程提醒闹钟，检查精确闹钟权限
        if (!canScheduleExactAlarms()) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_EXACT_ALARM_DENIED,
                message = "未开启精确闹钟权限，待办提醒可能延迟",
                severity = ProposalWarningSeverity.WARNING
            )
        }

        return ProposalValidationResult(
            proposalId = item.id,
            warnings = warnings,
            canCommit = canCommit
        )
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        return if (item.isUpdate) {
            commitUpdate(item)
        } else {
            commitCreate(item, nowMillis)
        }
    }

    private suspend fun commitCreate(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val title = (item.payloadString("title", "name") ?: item.title).trim()
        if (title.isEmpty()) throw IllegalArgumentException("缺少待办标题")

        val strategy = resolveStrategy(item, null)
        val startAt = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis"
        ) ?: nowMillis
        val endAt = item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis"
        )?.takeIf { it > startAt }
        val intervalCount = if (strategy == TodoEntity.STRATEGY_INTERVAL) {
            (item.payloadInt("intervalCount", "interval_count") ?: 2).coerceAtLeast(1)
        } else {
            null
        }
        val intervalUnit = if (strategy == TodoEntity.STRATEGY_INTERVAL) {
            val rawUnit = item.payloadString("intervalUnit", "interval_unit")?.uppercase()
            if (rawUnit == TodoEntity.UNIT_DAY) TodoEntity.UNIT_DAY else TodoEntity.UNIT_HOUR
        } else {
            null
        }
        val notifyMode = if (item.payloadString("notifyMode", "notify_mode").equals("STRONG", ignoreCase = true)) {
            TodoEntity.NOTIFY_STRONG
        } else {
            TodoEntity.NOTIFY_NORMAL
        }
        val strongEnabled = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled") ?: false
        val strongColor = item.payloadString("strongReminderColor", "strong_reminder_color")
        val notes = item.payloadString("notes", "note", "remark")?.trim()?.ifBlank { null }

        val entity = TodoEntity(
            title = title,
            notes = notes,
            strategy = strategy,
            startAt = startAt,
            endAt = endAt,
            intervalCount = intervalCount,
            intervalUnit = intervalUnit,
            notifyMode = notifyMode,
            enabled = true,
            createdAt = nowMillis,
            strongReminderEnabled = strongEnabled,
            strongReminderColor = strongColor
        )
        val id = saveTodo(entity)
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = id,
            moduleRoute = AiContextTab.CALENDAR.route,
            targetDateIso = epochMillisToIsoDate(startAt, zoneId)
        )
    }

    private suspend fun commitUpdate(item: ProposalItem): CommittedProposalRef {
        val targetId = item.targetId ?: throw IllegalArgumentException("缺少要修改的待办 ID")
        val existing = findTodo(targetId)
            ?: throw IllegalArgumentException("未找到待办 #$targetId")

        val newTitle = (item.payloadString("title", "name") ?: item.title).trim()
            .ifEmpty { existing.title }
        val newNotes = item.payloadString("notes", "note", "remark") ?: existing.notes
        val newStrategy = resolveStrategy(item, existing)
        val newStartAt = item.payloadEpochMillis(
            zoneId, "startAt", "start_at", "startMillis", "start_millis"
        ) ?: existing.startAt
        val newEndAt = item.payloadEpochMillis(
            zoneId, "endAt", "end_at", "endMillis", "end_millis"
        ) ?: existing.endAt
        val newNotifyMode = item.payloadString("notifyMode", "notify_mode")?.uppercase()?.takeIf {
            it == TodoEntity.NOTIFY_NORMAL || it == TodoEntity.NOTIFY_STRONG
        } ?: existing.notifyMode
        val newStrongEnabled = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled")
            ?: existing.strongReminderEnabled
        val newStrongColor = item.payloadString("strongReminderColor", "strong_reminder_color")
            ?: existing.strongReminderColor

        val updated = existing.copy(
            title = newTitle,
            notes = newNotes,
            strategy = newStrategy,
            startAt = newStartAt,
            endAt = newEndAt,
            notifyMode = newNotifyMode,
            strongReminderEnabled = newStrongEnabled,
            strongReminderColor = newStrongColor
        )
        saveTodo(updated)

        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_UPDATE,
            businessId = existing.id,
            moduleRoute = AiContextTab.CALENDAR.route,
            targetDateIso = epochMillisToIsoDate(newStartAt, zoneId),
            previousSnapshotJson = gson.toJson(existing)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        if (ref.action.equals(ProposalItem.ACTION_UPDATE, ignoreCase = true)) {
            val snapJson = ref.previousSnapshotJson
                ?: throw IllegalStateException("缺少待办 #${ref.businessId} 的回滚快照")
            val previous = gson.fromJson(snapJson, TodoEntity::class.java)
            saveTodo(previous)
        } else {
            deleteTodo(ref.businessId)
        }
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(
            route = AiContextTab.CALENDAR.route,
            dateIso = ref.targetDateIso,
            label = "去查看"
        )

    private fun resolveStrategy(item: ProposalItem, existing: TodoEntity?): String {
        val raw = item.payloadString("strategy")?.trim()?.uppercase()
        return when (raw) {
            TodoEntity.STRATEGY_TIME_POINT,
            TodoEntity.STRATEGY_WINDOW,
            TodoEntity.STRATEGY_INTERVAL -> raw
            else -> {
                if (existing != null) existing.strategy
                else if (item.payloadEpochMillis(zoneId, "endAt", "end_at", "endMillis", "end_millis") != null) {
                    TodoEntity.STRATEGY_WINDOW
                } else {
                    TodoEntity.STRATEGY_TIME_POINT
                }
            }
        }
    }

    companion object {
        fun fromRepository(
            context: Context,
            todoRepository: TodoRepository,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): TodoProposalHandler = TodoProposalHandler(
            findTodo = { id -> todoRepository.find(id) },
            saveTodo = { entity -> todoRepository.save(entity) },
            deleteTodo = { id -> todoRepository.delete(id) },
            canScheduleExactAlarms = { canScheduleExactAlarmsCompat(context) },
            zoneId = zoneId
        )
    }
}
