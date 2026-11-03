package com.example.focusreminder.focus.data

import com.example.focusreminder.Rule
import com.example.focusreminder.core.database.FocusRuleDao
import com.example.focusreminder.core.database.FocusRuleEntity
import com.example.focusreminder.core.notification.NotificationIds
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface UpsertRuleResult {
    data class Success(val rule: Rule) : UpsertRuleResult
    data class DuplicatePackage(val existing: Rule) : UpsertRuleResult
    data object NotificationIdExhausted : UpsertRuleResult
    data object InvalidRule : UpsertRuleResult
}

/**
 * 规则仓库：唯一规则约束、通知 ID 分配、内存快照供检测服务同步读取。
 * 检测服务在无障碍回调里不能 suspend，因此用 StateFlow 缓存当前规则。
 */
class FocusRuleRepository(
    private val dao: FocusRuleDao
) {
    private val _rules = MutableStateFlow<List<Rule>>(emptyList())
    val rules: StateFlow<List<Rule>> = _rules.asStateFlow()

    suspend fun refresh() {
        _rules.value = dao.loadAll().map { it.toDomain() }
    }

    fun currentEnabledRules(): List<Rule> = _rules.value.filter { it.enabled }

    fun currentRules(): List<Rule> = _rules.value

    suspend fun getRule(id: Long): Rule? = dao.findById(id)?.toDomain()

    suspend fun findByPackage(packageName: String): Rule? =
        dao.findByPackage(packageName)?.toDomain()

    suspend fun upsert(rule: Rule): UpsertRuleResult {
        if (rule.packageName.isBlank() || rule.thresholdMillis <= 0L) {
            return UpsertRuleResult.InvalidRule
        }

        val existingByPackage = dao.findByPackage(rule.packageName)
        if (existingByPackage != null && existingByPackage.id != rule.id) {
            return UpsertRuleResult.DuplicatePackage(existingByPackage.toDomain())
        }

        val now = System.currentTimeMillis()
        val isNew = rule.id == 0L
        val id = if (isNew) nextId() else rule.id
        val notificationId = if (isNew || rule.notificationId <= 0) {
            allocateNotificationId()
        } else {
            rule.notificationId
        }
        if (notificationId <= 0) {
            return UpsertRuleResult.NotificationIdExhausted
        }

        val entity = FocusRuleEntity(
            id = id,
            packageName = rule.packageName,
            appLabel = rule.appLabel.ifBlank { rule.packageName },
            thresholdMillis = rule.thresholdMillis,
            message = rule.message,
            repeatIntervalMillis = rule.repeatIntervalMillis.coerceAtLeast(0L),
            ackText = rule.ackText,
            closeText = rule.closeText,
            shortLeaveGraceMillis = rule.shortLeaveGraceMillis.coerceIn(
                0L,
                Rule.SHORT_LEAVE_GRACE_MAX_MIN * 60_000L
            ),
            enabled = rule.enabled,
            notificationId = notificationId,
            notificationSticky = rule.notificationSticky,
            swipeSnoozeMinutes = rule.swipeSnoozeMinutes.coerceAtLeast(1),
            interventionMode = rule.interventionMode,
            overlayTitle = rule.overlayTitle,
            overlayMessage = rule.overlayMessage,
            overlayLeaveText = rule.overlayLeaveText,
            overlayDelayText = rule.overlayDelayText,
            overlayRestText = rule.overlayRestText,
            createdAt = if (rule.createdAt > 0L) rule.createdAt else now,
            updatedAt = now,
            syncId = rule.syncId.ifBlank { UUID.randomUUID().toString() }
        )

        dao.upsert(entity)
        refresh()
        return UpsertRuleResult.Success(entity.toDomain())
    }

    suspend fun delete(id: Long) {
        dao.deleteById(id)
        refresh()
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        dao.setEnabled(id, enabled, System.currentTimeMillis())
        refresh()
    }

    private suspend fun nextId(): Long {
        var id = System.currentTimeMillis()
        while (dao.findById(id) != null) {
            id += 1
        }
        return id
    }

    private suspend fun allocateNotificationId(): Int {
        val next = (dao.maxNotificationId() ?: 0) + 1
        return if (next in NotificationIds.FOCUS_RULE_START..NotificationIds.FOCUS_RULE_END) {
            next
        } else {
            -1
        }
    }
}

fun FocusRuleEntity.toDomain(): Rule = Rule(
    id = id,
    packageName = packageName,
    appLabel = appLabel,
    thresholdMillis = thresholdMillis,
    message = message,
    repeatIntervalMillis = repeatIntervalMillis,
    ackText = ackText,
    closeText = closeText,
    shortLeaveGraceMillis = shortLeaveGraceMillis,
    notificationId = notificationId,
    enabled = enabled,
    notificationSticky = notificationSticky,
    swipeSnoozeMinutes = swipeSnoozeMinutes.coerceAtLeast(1),
    interventionMode = interventionMode,
    overlayTitle = overlayTitle,
    overlayMessage = overlayMessage,
    overlayLeaveText = overlayLeaveText,
    overlayDelayText = overlayDelayText,
    overlayRestText = overlayRestText,
    createdAt = createdAt,
    updatedAt = updatedAt,
    syncId = syncId
)
