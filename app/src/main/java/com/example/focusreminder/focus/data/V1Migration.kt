package com.example.focusreminder.focus.data

import android.content.Context
import com.example.focusreminder.Rule
import com.example.focusreminder.core.database.FocusRuleDao
import com.example.focusreminder.core.database.FocusRuleEntity
import com.example.focusreminder.core.notification.NotificationIds
import java.util.UUID
import org.json.JSONArray

/**
 * v1 SharedPreferences -> Room 迁移。
 * - 原 JSON 完整备份到 focusbook_prefs，不删除旧数据。
 * - 同一包名只保留一条规则，重复规则计数并在 UI 提示。
 * - 解析失败不静默丢失：保留原文并记录错误标志。
 */
class V1Migration(
    private val context: Context,
    private val dao: FocusRuleDao,
    private val repository: FocusRuleRepository
) {
    suspend fun migrateIfNeeded() {
        val prefs = context.getSharedPreferences(BOOK_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MIGRATED, false)) {
            repository.refresh()
            return
        }

        val oldPrefs = context.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
        val raw = oldPrefs.getString(OLD_RULES_KEY, null)
        if (raw.isNullOrBlank()) {
            markMigrated(prefs, parseErrors = 0, duplicates = 0, inserted = 0)
            repository.refresh()
            return
        }

        if (!prefs.contains(KEY_BACKUP)) {
            prefs.edit().putString(KEY_BACKUP, raw).apply()
        }

        val array = try {
            JSONArray(raw)
        } catch (_: Exception) {
            prefs.edit()
                .putBoolean(KEY_ERROR, true)
                .putInt(KEY_PARSE_ERRORS, 1)
                .apply()
            markMigrated(prefs, parseErrors = 1, duplicates = 0, inserted = 0)
            repository.refresh()
            return
        }

        val parsed = mutableListOf<Rule>()
        var parseErrors = 0
        for (i in 0 until array.length()) {
            try {
                parsed += Rule.fromJson(array.getJSONObject(i))
            } catch (_: Exception) {
                parseErrors += 1
            }
        }

        val deduped = LinkedHashMap<String, Rule>()
        var duplicates = 0
        for (rule in parsed) {
            if (deduped.putIfAbsent(rule.packageName, rule) != null) {
                duplicates += 1
            }
        }

        val now = System.currentTimeMillis()
        var nextNotificationId = (dao.maxNotificationId() ?: 0) + 1
        var inserted = 0

        for ((offset, old) in deduped.values.withIndex()) {
            if (nextNotificationId > NotificationIds.FOCUS_RULE_END) break
            val id = if (dao.findById(old.id) == null) {
                old.id
            } else {
                now + offset
            }
            val entity = FocusRuleEntity(
                id = id,
                packageName = old.packageName,
                appLabel = old.appLabel.ifBlank { old.packageName },
                thresholdMillis = old.thresholdMillis,
                message = old.message,
                repeatIntervalMillis = old.repeatIntervalMillis.coerceAtLeast(0L),
                ackText = old.ackText,
                closeText = old.closeText,
                shortLeaveGraceMillis = old.shortLeaveGraceMillis.coerceIn(
                    0L,
                    Rule.SHORT_LEAVE_GRACE_MAX_MIN * 60_000L
                ),
                enabled = true,
                notificationId = nextNotificationId++,
                createdAt = if (old.createdAt > 0L) old.createdAt else now,
                updatedAt = now,
                syncId = old.syncId.ifBlank { UUID.randomUUID().toString() }
            )
            dao.upsert(entity)
            inserted += 1
        }

        markMigrated(
            prefs = prefs,
            parseErrors = parseErrors,
            duplicates = duplicates,
            inserted = inserted
        )
        repository.refresh()
    }

    private fun markMigrated(
        prefs: android.content.SharedPreferences,
        parseErrors: Int,
        duplicates: Int,
        inserted: Int
    ) {
        prefs.edit()
            .putBoolean(KEY_MIGRATED, true)
            .putBoolean(KEY_ERROR, parseErrors > 0)
            .putInt(KEY_PARSE_ERRORS, parseErrors)
            .putInt(KEY_DUPLICATES, duplicates)
            .putInt(KEY_INSERTED, inserted)
            .apply()
    }

    companion object {
        private const val OLD_PREFS = "focus_reminder_prefs"
        private const val OLD_RULES_KEY = "rules"
        private const val BOOK_PREFS = "focusbook_prefs"

        const val KEY_MIGRATED = "v1Migrated"
        const val KEY_ERROR = "v1MigrationError"
        const val KEY_PARSE_ERRORS = "v1ParseErrors"
        const val KEY_DUPLICATES = "v1Duplicates"
        const val KEY_INSERTED = "v1Inserted"
        private const val KEY_BACKUP = "v1RulesBackup"
    }
}
