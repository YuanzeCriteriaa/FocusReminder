package com.example.focusreminder.focus.preset

import android.content.Context
import com.example.focusreminder.Rule
import com.example.focusreminder.focus.data.FocusRuleRepository
import com.google.gson.Gson
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class FocusPreset(
    val id: String,
    val name: String,
    val rules: List<Rule>,
    val isDefault: Boolean = false,
    val createdAt: Long = 0L
)

data class FocusPresetState(
    val presets: List<FocusPreset> = emptyList(),
    val activePresetId: String = "",
    val activeUntil: Long = 0L,
    val defaultPresetId: String = "",
    val schemaVersion: Int = 1
) {
    val activePreset: FocusPreset?
        get() = presets.firstOrNull { it.id == activePresetId }
            ?: presets.firstOrNull { it.id == defaultPresetId }

    val activeRulePackages: Set<String>
        get() = activePreset?.rules?.map { it.packageName }?.toSet().orEmpty()
}

/**
 * 预设以完整规则快照保存在本地偏好中；切换预设时把快照映射回固定 ruleId 的
 * focus_rule 表，保证会话累计和统计 ID 不因切换而断裂。
 */
class FocusPresetManager(
    context: Context,
    private val repository: FocusRuleRepository
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val mutex = Mutex()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<FocusPresetState> = _state.asStateFlow()

    suspend fun ensureInitialized() = mutex.withLock {
        if (_state.value.presets.isNotEmpty()) {
            repairState()
            return@withLock
        }
        if (repository.currentRules().isEmpty()) {
            repository.refresh()
        }
        val now = System.currentTimeMillis()
        val default = FocusPreset(
            id = UUID.randomUUID().toString(),
            name = "默认",
            rules = repository.currentRules().map { it.snapshot() },
            isDefault = true,
            createdAt = now
        )
        val next = FocusPresetState(
            presets = listOf(default),
            activePresetId = default.id,
            activeUntil = 0L,
            defaultPresetId = default.id
        )
        updateState(next)
    }

    suspend fun switchPreset(id: String, durationMillis: Long = 0L): Boolean = mutex.withLock {
        repairState()
        val current = _state.value
        val captured = captureActive(current)
        val target = captured.presets.firstOrNull { it.id == id } ?: return@withLock false
        val targetRules = target.rules.map { snapshot ->
            val existing = repository.findByPackage(snapshot.packageName)
            snapshot.copy(
                id = existing?.id ?: 0L,
                notificationId = existing?.notificationId ?: 0,
                createdAt = existing?.createdAt ?: 0L,
                updatedAt = existing?.updatedAt ?: 0L,
                syncId = existing?.syncId.orEmpty()
            )
        }
        targetRules.forEach { repository.upsert(it) }
        val packageSet = target.rules.map { it.packageName }.toSet()
        repository.currentRules()
            .filter { it.packageName !in packageSet && it.enabled }
            .forEach { repository.setEnabled(it.id, false) }
        repository.refresh()

        val until = if (target.isDefault) 0L else {
            if (durationMillis > 0L) System.currentTimeMillis() + durationMillis else 0L
        }
        val next = captured.copy(
            activePresetId = target.id,
            activeUntil = until,
            defaultPresetId = current.defaultPresetId
        )
        updateState(next)
        true
    }

    suspend fun checkExpiry() {
        val current = _state.value
        if (current.activeUntil <= 0L || System.currentTimeMillis() < current.activeUntil) return
        switchPreset(current.defaultPresetId, 0L)
    }

    suspend fun createPreset(name: String, copyActiveRules: Boolean): String = mutex.withLock {
        repairState()
        val current = _state.value
        val captured = captureActive(current)
        val sourceRules = if (copyActiveRules) {
            captured.activePreset?.rules.orEmpty()
        } else {
            emptyList()
        }
        val preset = FocusPreset(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "新预设" },
            rules = sourceRules.map { it.snapshot() },
            isDefault = false,
            createdAt = System.currentTimeMillis()
        )
        updateState(captured.copy(presets = captured.presets + preset))
        preset.id
    }

    suspend fun renamePreset(id: String, name: String) = mutex.withLock {
        val current = _state.value
        val trimmed = name.trim()
        if (trimmed.isBlank()) return@withLock
        updateState(
            current.copy(
                presets = current.presets.map {
                    if (it.id == id) it.copy(name = trimmed) else it
                }
            )
        )
    }

    suspend fun deletePreset(id: String): Boolean = mutex.withLock {
        val current = _state.value
        val preset = current.presets.firstOrNull { it.id == id } ?: return@withLock false
        if (preset.isDefault || id == current.activePresetId) return@withLock false
        updateState(current.copy(presets = current.presets.filterNot { it.id == id }))
        true
    }

    suspend fun upsertActiveRule(rule: Rule) = mutex.withLock {
        val current = _state.value
        val active = current.activePreset ?: return@withLock
        val rules = active.rules.toMutableList()
        val index = rules.indexOfFirst { it.packageName == rule.packageName }
        val snapshot = rule.snapshot()
        if (index >= 0) rules[index] = snapshot else rules += snapshot
        val updatedPreset = active.copy(rules = rules)
        updateState(
            current.copy(
                presets = current.presets.map {
                    if (it.id == active.id) updatedPreset else it
                }
            )
        )
    }

    suspend fun removeActiveRule(packageName: String) = mutex.withLock {
        val current = _state.value
        val active = current.activePreset ?: return@withLock
        val updatedPreset = active.copy(
            rules = active.rules.filterNot { it.packageName == packageName }
        )
        updateState(
            current.copy(
                presets = current.presets.map {
                    if (it.id == active.id) updatedPreset else it
                }
            )
        )
    }

    suspend fun setActiveRuleEnabled(packageName: String, enabled: Boolean) = mutex.withLock {
        val current = _state.value
        val active = current.activePreset ?: return@withLock
        val updatedPreset = active.copy(
            rules = active.rules.map {
                if (it.packageName == packageName) it.copy(enabled = enabled) else it
            }
        )
        updateState(
            current.copy(
                presets = current.presets.map {
                    if (it.id == active.id) updatedPreset else it
                }
            )
        )
    }

    private suspend fun captureActive(current: FocusPresetState): FocusPresetState {
        val active = current.activePreset ?: return current
        val rules = active.rules.mapNotNull { snapshot ->
            repository.findByPackage(snapshot.packageName)?.snapshot()
        }
        val updated = active.copy(rules = rules)
        return current.copy(
            presets = current.presets.map { if (it.id == active.id) updated else it }
        )
    }

    private fun repairState() {
        val current = _state.value
        if (current.presets.isEmpty()) return
        val default = current.presets.firstOrNull { it.isDefault }
            ?: current.presets.first().copy(isDefault = true)
        val presets = current.presets.map {
            if (it.id == default.id) default else it
        }
        val activeId = current.activePresetId.takeIf { id ->
            presets.any { it.id == id }
        } ?: default.id
        val next = current.copy(
            presets = presets,
            activePresetId = activeId,
            defaultPresetId = default.id
        )
        if (next != current) updateState(next)
    }

    private fun updateState(state: FocusPresetState) {
        _state.value = state
        prefs.edit().putString(KEY_STATE, gson.toJson(state)).apply()
    }

    private fun load(): FocusPresetState {
        val raw = prefs.getString(KEY_STATE, null) ?: return FocusPresetState()
        val state = runCatching { gson.fromJson(raw, FocusPresetState::class.java) }
            .getOrNull() ?: return FocusPresetState()
        if (state.schemaVersion >= STATE_SCHEMA_VERSION) return state
        val upgraded = state.copy(
            schemaVersion = STATE_SCHEMA_VERSION,
            presets = state.presets.map { preset ->
                preset.copy(
                    rules = preset.rules.map { rule ->
                        rule.copy(
                            notificationSticky = true,
                            swipeSnoozeMinutes = Rule.DEFAULT_SWIPE_SNOOZE_MINUTES
                        )
                    }
                )
            }
        )
        prefs.edit().putString(KEY_STATE, gson.toJson(upgraded)).apply()
        return upgraded
    }

    private fun Rule.snapshot(): Rule = copy(
        id = 0L,
        notificationId = 0,
        createdAt = 0L,
        updatedAt = 0L,
        syncId = ""
    )

    companion object {
        private const val PREFS_NAME = "focusbook_prefs"
        private const val KEY_STATE = "focus_preset_state"
        private const val STATE_SCHEMA_VERSION = 1
    }
}
