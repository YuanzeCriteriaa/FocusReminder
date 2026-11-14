package com.example.focusreminder.focus.ui

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.MonitorState
import com.example.focusreminder.Rule
import com.example.focusreminder.SessionStore
import com.example.focusreminder.focus.data.UpsertRuleResult
import com.example.focusreminder.focus.data.V1Migration
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.focus.preset.TimetableFocusLink
import com.example.focusreminder.focus.preset.TimetableFocusScheduler
import com.example.focusreminder.focus.service.HealthCheckScheduler
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class FocusUiState(
    val rules: List<Rule> = emptyList(),
    val presets: List<FocusPreset> = emptyList(),
    val activePresetId: String = "",
    val activePresetName: String = "",
    val activeUntil: Long = 0L,
    val defaultPresetId: String = "",
    val monitorEnabled: Boolean = false,
    val pausedUntil: Long = 0L,
    val heartbeat: Long = 0L,
    val now: Long = System.currentTimeMillis(),
    val notificationPermission: Boolean = true,
    val usageAccess: Boolean = true,
    val batteryOptimized: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val accessibilityRunning: Boolean = false,
    val migrationError: Boolean = false,
    val duplicateCount: Int = 0
) {
    val paused: Boolean get() = pausedUntil > now
}

sealed interface FocusEvent {
    data class Message(val text: String) : FocusEvent
    data object RequestNotification : FocusEvent
    data object OpenUsageAccess : FocusEvent
    data object OpenBatteryOptimization : FocusEvent
    data object OpenAccessibility : FocusEvent
}

class FocusViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context = application.applicationContext
    private val container = (application as FocusBookApplication).container
    private val repository = container.focusRuleRepository
    private val presetManager = container.focusPresetManager
    private val statsRepository = container.focusStatsRepository
    private val sessionStore = SessionStore(context)
    private val monitorState = MonitorState(context)

    private val _state = MutableStateFlow(FocusUiState())
    val state: StateFlow<FocusUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<FocusEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<FocusEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            presetManager.ensureInitialized()
            presetManager.checkExpiry()
        }
        viewModelScope.launch {
            combine(presetManager.state, repository.rules) { presetState, rules ->
                val active = presetState.activePreset
                val packages = active?.rules?.map { it.packageName }?.toSet().orEmpty()
                rules.filter { it.packageName in packages } to presetState
            }.collect { (rules, presetState) ->
                _state.update {
                    it.copy(
                        rules = rules,
                        presets = presetState.presets,
                        activePresetId = presetState.activePresetId,
                        activePresetName = presetState.activePreset?.name.orEmpty(),
                        activeUntil = presetState.activeUntil,
                        defaultPresetId = presetState.defaultPresetId
                    )
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                refreshRuntime()
                presetManager.checkExpiry()
                delay(2_000L)
            }
        }
        refresh()
    }

    fun refresh() {
        refreshPermissions()
        refreshRuntime()
    }

    private fun refreshRuntime() {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences("focusbook_prefs", Context.MODE_PRIVATE)
        _state.update {
            it.copy(
                now = now,
                monitorEnabled = monitorState.enabled,
                pausedUntil = monitorState.pausedUntil,
                heartbeat = MonitorAccessibilityService.currentHeartbeat(context),
                migrationError = prefs.getBoolean(V1Migration.KEY_ERROR, false),
                duplicateCount = prefs.getInt(V1Migration.KEY_DUPLICATES, 0)
            )
        }
    }

    private fun refreshPermissions() {
        _state.update {
            it.copy(
                notificationPermission = hasNotificationPermission(),
                usageAccess = hasUsageAccess(),
                batteryOptimized = isIgnoringBatteryOptimizations(),
                accessibilityEnabled = MonitorAccessibilityService.isEnabled(context),
                accessibilityRunning = MonitorAccessibilityService.isActuallyRunning(context)
            )
        }
    }

    fun startMonitoring() {
        when {
            !_state.value.notificationPermission -> emit(FocusEvent.RequestNotification)
            !_state.value.batteryOptimized -> emit(FocusEvent.OpenBatteryOptimization)
            !_state.value.usageAccess -> emit(FocusEvent.OpenUsageAccess)
            !_state.value.accessibilityEnabled -> emit(FocusEvent.OpenAccessibility)
            else -> {
                monitorState.enabled = true
                monitorState.enabledAt = System.currentTimeMillis()
                monitorState.pausedUntil = 0L
                HealthCheckScheduler.schedule(context)
                MonitorAccessibilityService.cancelHealthNotification(context)
                refresh()
                emit(FocusEvent.Message("监控已启动"))
            }
        }
    }

    fun stopMonitoring() {
        monitorState.enabled = false
        monitorState.pausedUntil = 0L
        val now = System.currentTimeMillis()
        repository.currentRules().forEach { rule ->
            val start = sessionStore.getStart(rule.id)
            if (start != 0L) {
                sessionStore.pause(rule.id, now)
                viewModelScope.launch {
                    statsRepository.recordSegment(rule.id, rule.packageName, start, now)
                }
            }
        }
        sessionStore.clearActive()
        HealthCheckScheduler.cancel(context)
        MonitorAccessibilityService.cancelHealthNotification(context)
        refresh()
        emit(FocusEvent.Message("监控已停止"))
    }

    fun pause(minutes: Int?) {
        val now = System.currentTimeMillis()
        val until = if (minutes == null) {
            LocalDate.now().plusDays(1)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } else {
            now + minutes * 60_000L
        }
        monitorState.pausedUntil = until
        repository.currentRules().forEach { rule ->
            val start = sessionStore.getStart(rule.id)
            if (start != 0L) {
                sessionStore.pause(rule.id, now)
                viewModelScope.launch {
                    statsRepository.recordSegment(rule.id, rule.packageName, start, now)
                }
            }
        }
        HealthCheckScheduler.cancel(context)
        MonitorAccessibilityService.cancelHealthNotification(context)
        refresh()
        emit(FocusEvent.Message("已暂停监控"))
    }

    fun resume() {
        monitorState.pausedUntil = 0L
        if (monitorState.enabled) {
            HealthCheckScheduler.schedule(context)
        }
        refresh()
        emit(FocusEvent.Message("已恢复监控"))
    }

    fun setRuleEnabled(rule: Rule, enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(rule.id, enabled)
            presetManager.setActiveRuleEnabled(rule.packageName, enabled)
        }
    }

    fun switchPreset(id: String, durationMillis: Long) {
        viewModelScope.launch {
            // 课表联动（v2.9.7）：上课时段内手动开新专注一律收编为上课模式预设，
            // 时长压到本节下课——避免同一时段两套规则打架（与强制覆盖原则一致）。
            var targetId = id
            var targetDuration = durationMillis
            var coerced = false
            val linkConfig = TimetableFocusLink.load(context)
            if (linkConfig.configured && id != linkConfig.presetId) {
                val window = TimetableFocusScheduler.currentWindow(context, linkConfig)
                if (window != null) {
                    targetId = linkConfig.presetId
                    targetDuration = (window.endAt - System.currentTimeMillis())
                        .coerceAtLeast(60_000L)
                    coerced = true
                }
            }
            val success = presetManager.switchPreset(targetId, targetDuration)
            repository.refresh()
            if (success) {
                emit(
                    FocusEvent.Message(
                        if (coerced) "当前处于上课时段，已沿用课表联动预设"
                        else "已切换提醒预设"
                    )
                )
            }
        }
    }

    /** 保存课表联动配置并立即对账重排（开关/选预设/改提前量共用入口）。 */
    fun saveTimetableFocusLink(config: TimetableFocusLink.Config) {
        viewModelScope.launch {
            TimetableFocusLink.save(context, config)
            TimetableFocusScheduler.reconcileAndSchedule(context)
            emit(
                FocusEvent.Message(
                    if (config.configured) "课表联动已保存" else "课表联动已关闭"
                )
            )
        }
    }

    fun createPreset(name: String, copyCurrent: Boolean) {
        viewModelScope.launch {
            presetManager.createPreset(name, copyCurrent)
            emit(FocusEvent.Message("已创建预设「${name.ifBlank { "新预设" }}」"))
        }
    }

    fun renamePreset(id: String, name: String) {
        viewModelScope.launch { presetManager.renamePreset(id, name) }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch {
            val deleted = presetManager.deletePreset(id)
            emit(
                FocusEvent.Message(
                    if (deleted) "预设已删除" else "默认预设或当前预设不能删除"
                )
            )
        }
    }

    fun deleteRule(rule: Rule) {
        viewModelScope.launch {
            val start = sessionStore.getStart(rule.id)
            if (start != 0L) {
                val now = System.currentTimeMillis()
                sessionStore.pause(rule.id, now)
                statsRepository.recordSegment(rule.id, rule.packageName, start, now)
            }
            repository.delete(rule.id)
            presetManager.removeActiveRule(rule.packageName)
            sessionStore.resetRule(rule.id)
            if (repository.currentRules().isEmpty() && monitorState.enabled) {
                stopMonitoring()
            }
            emit(FocusEvent.Message("已删除「${rule.appLabel}」"))
        }
    }

    fun saveRule(rule: Rule) {
        viewModelScope.launch {
            when (val result = repository.upsert(rule)) {
                is UpsertRuleResult.Success -> {
                    presetManager.upsertActiveRule(result.rule)
                    emit(FocusEvent.Message("已保存「${result.rule.appLabel}」"))
                }

                is UpsertRuleResult.DuplicatePackage -> {
                    val existing = result.existing
                    val alreadyInActivePreset = _state.value.rules
                        .any { it.packageName == existing.packageName }
                    if (alreadyInActivePreset) {
                        emit(FocusEvent.Message("「${existing.appLabel}」在当前预设已有规则，请直接编辑"))
                    } else {
                        // 同一应用在不同预设中使用同一 canonical ruleId，但各自保存不同设置。
                        val attached = rule.copy(
                            id = existing.id,
                            notificationId = existing.notificationId,
                            createdAt = existing.createdAt,
                            syncId = existing.syncId
                        )
                        when (val retry = repository.upsert(attached)) {
                            is UpsertRuleResult.Success -> {
                                presetManager.upsertActiveRule(retry.rule)
                                emit(
                                    FocusEvent.Message(
                                        "已把「${retry.rule.appLabel}」添加到当前预设"
                                    )
                                )
                            }

                            UpsertRuleResult.NotificationIdExhausted ->
                                emit(FocusEvent.Message("通知 ID 已用尽，请先删除旧规则"))

                            UpsertRuleResult.InvalidRule ->
                                emit(FocusEvent.Message("请检查应用、停留时长和宽限"))

                            is UpsertRuleResult.DuplicatePackage ->
                                emit(FocusEvent.Message("「${existing.appLabel}」已有规则，请直接编辑"))
                        }
                    }
                }

                UpsertRuleResult.NotificationIdExhausted -> {
                    emit(FocusEvent.Message("通知 ID 已用尽，请先删除旧规则"))
                }

                UpsertRuleResult.InvalidRule -> {
                    emit(FocusEvent.Message("请检查应用、停留时长和宽限"))
                }
            }
        }
    }

    fun elapsedOf(rule: Rule): Long {
        return sessionStore.getTotalElapsed(rule.id, _state.value.now)
    }

    fun progressOf(rule: Rule): Float {
        if (rule.thresholdMillis <= 0L) return 0f
        return (elapsedOf(rule).toFloat() / rule.thresholdMillis.toFloat()).coerceAtLeast(0f)
    }

    fun heartbeatAge(): Long {
        val heartbeat = _state.value.heartbeat
        if (heartbeat <= 0L) return -1L
        return (_state.value.now - heartbeat).coerceAtLeast(0L)
    }

    fun formatDuration(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
    }

    fun formatClock(epochMillis: Long): String {
        val dateTime = java.time.Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
        return String.format(
            java.util.Locale.getDefault(),
            "%02d:%02d",
            dateTime.hour,
            dateTime.minute
        )
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private fun emit(event: FocusEvent) {
        viewModelScope.launch { _events.emit(event) }
    }
}
