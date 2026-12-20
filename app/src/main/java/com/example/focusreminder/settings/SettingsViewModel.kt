package com.example.focusreminder.settings

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.calendar.data.CalendarReminderScheduler
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.notifications.DraftNotifications
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ExportFormat {
    ZIP,
    JSON,
    CSV
}

/** 待导出内容：持有写入器而非字节，选好 SAF 位置后才落盘，避免大数据在内存里攒三份拷贝。 */
class PendingExport(
    val fileName: String,
    val mimeType: String,
    val writeTo: suspend (OutputStream) -> Unit
)

data class SettingsUiState(
    val accessibilityEnabled: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val notificationPermission: Boolean = false,
    val exactAlarmAllowed: Boolean = true,
    val notificationListenerEnabled: Boolean = false,
    val draftCaptureEnabled: Boolean = false,
    val pendingDraftCount: Int = 0,
    val focusRuleCount: Int = 0,
    val transactionCount: Int = 0,
    val eventCount: Int = 0,
    val taskCount: Int = 0,
    val todoCount: Int = 0,
    val appVersion: String = "",
    val busy: Boolean = false,
    val pendingExport: PendingExport? = null,
    val restoreUri: Uri? = null,
    val message: String? = null
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FocusBookApplication
    private val container = app.container

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    /** 课程作业导入（Canvas API）设置卡状态。 */
    data class CanvasImportUiState(
        val config: com.example.focusreminder.todo.canvas.CanvasImportConfig.Config =
            com.example.focusreminder.todo.canvas.CanvasImportConfig.Config(),
        val importing: Boolean = false,
        val message: String? = null,
        val lastImportLabel: String? = null,
        val lastAutoLabel: String? = null
    )

    private val _canvasState = MutableStateFlow(CanvasImportUiState())
    val canvasState: StateFlow<CanvasImportUiState> = _canvasState.asStateFlow()

    // 强引用持有 SharedPreferences 监听器：自动导入（含开开关补导/测试/周期任务）落盘即刻刷新 UI
    private val canvasStatusListener =
        com.example.focusreminder.todo.canvas.CanvasImportConfig.registerStatusListener(app) {
            refreshCanvasStatus()
        }

    init {
        refresh()
        _canvasState.update {
            it.copy(
                config = com.example.focusreminder.todo.canvas.CanvasImportConfig.load(app),
                lastImportLabel = com.example.focusreminder.todo.canvas.CanvasImportConfig.lastImportLabel(app),
                lastAutoLabel = com.example.focusreminder.todo.canvas.CanvasImportConfig.lastAutoSummary(app)
            )
        }
    }

    override fun onCleared() {
        com.example.focusreminder.todo.canvas.CanvasImportConfig.unregisterStatusListener(
            app,
            canvasStatusListener
        )
        super.onCleared()
    }

    /** 保存 Canvas 导入配置（地址/密钥/自动导入开关），改动即持久化；开关变化时重排自动导入任务。 */
    fun saveCanvasConfig(
        config: com.example.focusreminder.todo.canvas.CanvasImportConfig.Config
    ) {
        val effective = config.effective()
        val previous = com.example.focusreminder.todo.canvas.CanvasImportConfig.load(app)
        com.example.focusreminder.todo.canvas.CanvasImportConfig.save(app, effective)
        _canvasState.update { it.copy(config = effective) }
        if (previous.autoEnabled != effective.autoEnabled) {
            com.example.focusreminder.todo.canvas.CanvasAutoImportScheduler.schedule(app, effective)
        }
    }

    /** 重读导入状态行：自动导入在 Worker 里异步完成后，刷新设置卡显示用。 */
    fun refreshCanvasStatus() {
        _canvasState.update {
            it.copy(
                lastImportLabel = com.example.focusreminder.todo.canvas.CanvasImportConfig.lastImportLabel(app),
                lastAutoLabel = com.example.focusreminder.todo.canvas.CanvasImportConfig.lastAutoSummary(app)
            )
        }
    }

    /** 手动导入：拉 Canvas 未截止作业 → 对账落库为待办（强提醒走 TodoRepository 全套）。 */
    fun importCanvasAssignments() {
        val current = _canvasState.value
        if (current.importing) return
        if (!current.config.configured) {
            _canvasState.update { it.copy(message = "请先填写 API 密钥") }
            return
        }
        _canvasState.update { it.copy(importing = true, message = null) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { container.canvasImportManager.import() }
            }
            result.onSuccess { r ->
                val summary = "导入完成（共 ${r.total} 个未截止作业）：${r.summary()}"
                _canvasState.update {
                    it.copy(
                        importing = false,
                        message = summary,
                        lastImportLabel = com.example.focusreminder.todo.canvas.CanvasImportConfig.lastImportLabel(app)
                            ?: r.summary()
                    )
                }
            }.onFailure { error ->
                _canvasState.update {
                    it.copy(
                        importing = false,
                        message = "导入失败：${error.message ?: "未知错误"}"
                    )
                }
            }
            refresh()
        }
    }

    fun clearCanvasMessage() {
        _canvasState.update { it.copy(message = null) }
    }

    fun refresh() {
        refreshCanvasStatus()
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val powerManager = app.getSystemService(PowerManager::class.java)
                SettingsUiState(
                    accessibilityEnabled = MonitorAccessibilityService.isEnabled(app),
                    batteryOptimizationIgnored = powerManager?.isIgnoringBatteryOptimizations(
                        app.packageName
                    ) ?: false,
                    notificationPermission = hasNotificationPermission(),
                    exactAlarmAllowed = CalendarReminderScheduler.canScheduleExact(app),
                    notificationListenerEnabled = isNotificationListenerEnabled(),
                    draftCaptureEnabled = container.notificationDraftRepository.isCaptureEnabled(),
                    pendingDraftCount = container.database.paymentDraftDao().countPending(),
                    focusRuleCount = container.database.focusRuleDao().count(),
                    transactionCount = container.database.bookTransactionDao().count(),
                    eventCount = container.database.calendarEventDao().count(),
                    taskCount = container.database.calendarTaskDao().count(),
                    todoCount = container.database.todoDao().countActive(),
                    appVersion = appVersion()
                )
            }
            _state.update { current ->
                current.copy(
                    accessibilityEnabled = snapshot.accessibilityEnabled,
                    batteryOptimizationIgnored = snapshot.batteryOptimizationIgnored,
                    notificationPermission = snapshot.notificationPermission,
                    exactAlarmAllowed = snapshot.exactAlarmAllowed,
                    notificationListenerEnabled = snapshot.notificationListenerEnabled,
                    draftCaptureEnabled = snapshot.draftCaptureEnabled,
                    pendingDraftCount = snapshot.pendingDraftCount,
                    focusRuleCount = snapshot.focusRuleCount,
                    transactionCount = snapshot.transactionCount,
                    eventCount = snapshot.eventCount,
                    taskCount = snapshot.taskCount,
                    todoCount = snapshot.todoCount,
                    appVersion = snapshot.appVersion
                )
            }
        }
    }

    fun isNotificationListenerEnabled(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(app)
            .contains(app.packageName)

    fun prepareExport(format: ExportFormat) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val result = runCatching {
                when (format) {
                    ExportFormat.ZIP -> PendingExport(
                        fileName = defaultName("focusbook-backup", "zip"),
                        mimeType = "application/zip",
                        writeTo = { output ->
                            container.backupRepository.writeBackupZip(output)
                        }
                    )

                    ExportFormat.JSON -> PendingExport(
                        fileName = defaultName("focusbook-backup", "json"),
                        mimeType = "application/json",
                        writeTo = { output ->
                            container.backupRepository.writeBackupJsonTo(output)
                        }
                    )

                    ExportFormat.CSV -> PendingExport(
                        fileName = defaultName("账单流水", "csv"),
                        mimeType = "text/csv",
                        writeTo = { output ->
                            container.backupRepository.writeTransactionsCsvTo(output)
                        }
                    )
                }
            }
            result.onSuccess { export ->
                _state.update { it.copy(busy = false, pendingExport = export) }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        busy = false,
                        message = "导出失败：${error.message ?: "未知错误"}"
                    )
                }
            }
        }
    }

    fun writeExport(uri: Uri) {
        val export = _state.value.pendingExport ?: return
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { output ->
                        export.writeTo(output)
                    } ?: error("无法写入所选位置")
                }
            }
            _state.update {
                it.copy(
                    pendingExport = null,
                    message = if (result.isSuccess) "已导出 ${export.fileName}" else {
                        "导出失败：${result.exceptionOrNull()?.message ?: "未知错误"}"
                    }
                )
            }
        }
    }

    fun cancelExport() {
        _state.update { it.copy(pendingExport = null) }
    }

    fun setRestoreUri(uri: Uri?) {
        _state.update { it.copy(restoreUri = uri) }
    }

    fun restoreBackup() {
        val uri = _state.value.restoreUri ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, restoreUri = null, message = null) }
        viewModelScope.launch {
            val result = runCatching {
                // v2.9.17：ZIP 备份走流式解包（含附件文件），JSON 走原路径。
                val isZip = runCatching {
                    app.contentResolver.getType(uri)?.contains("zip") == true
                }.getOrDefault(false) || uri.toString().lowercase().let {
                    it.endsWith(".zip") || it.contains("%2ezip")
                }
                // 恢复前快照本机待办 ID：恢复覆盖删除的待办不经过 delete，
                // 其旧闹钟不会自动撤除，导入后按缺失情况补 cancelRuntime。
                val oldTodoIds = container.todoRepository.loadAll().map { it.id }
                val importResult = if (isZip) {
                    withContext(Dispatchers.IO) {
                        app.contentResolver.openInputStream(uri)?.use { input ->
                            container.backupRepository.restoreFromZip(input)
                        } ?: error("无法读取备份文件")
                    }
                } else {
                    val text = withContext(Dispatchers.IO) {
                        app.contentResolver.openInputStream(uri)?.use { input ->
                            readTextLimited(input)
                        } ?: error("无法读取备份文件")
                    }
                    container.backupRepository.importJson(text).also {
                        // JSON 备份不含附件文件：缺文件的行清掉 + 孤儿文件扫掉，
                        // 同机重装场景（文件还在磁盘）附件可存活。
                        container.bookkeepingRepository.pruneMissingAttachments()
                        container.bookkeepingRepository.sweepOrphanAttachmentFiles()
                    }
                }
                container.focusRuleRepository.refresh()
                container.bookkeepingRepository.ensureSeeded()
                container.calendarRepository.ensureSeeded()
                container.calendarRepository.rescheduleAll(app)
                container.assignmentRepository.rescheduleAll()
                container.reminderRepository.rescheduleAll()
                container.todoRepository.rescheduleAll()
                container.todoRepository.cancelRuntimeForMissing(oldTodoIds)
                // 课表联动专注：恢复后对账重排（ICS 不进备份，课表可能为空，逻辑容忍无课）
                com.example.focusreminder.focus.preset.TimetableFocusScheduler
                    .reconcileAndSchedule(app)
                // 专注计时：恢复后确保默认链/打卡项存在并重算运行态
                runCatching {
                    container.focusTimerRepository.ensureSeeded()
                    container.focusTimerController.reconcile()
                }
                importResult
            }
                result.onSuccess { restored ->
                    _state.update {
                        it.copy(
                            busy = false,
                            message = "恢复完成：规则 ${restored.focusRules} 条、" +
                                "流水 ${restored.bookTransactions} 笔、" +
                                "附件 ${restored.bookAttachments} 个、" +
                                "日程 ${restored.calendarEvents} 个、" +
                                "截止 ${restored.calendarTasks} 个、" +
                                "提醒 ${restored.reminderItems} 条、" +
                                "待办 ${restored.todoItems} 条、" +
                                "作业 ${restored.assignments} 个、" +
                                "专注记录 ${restored.focusTimerSessions} 条"
                        )
                    }
                    refresh()
                }.onFailure { error ->
                _state.update {
                    it.copy(
                        busy = false,
                        message = "恢复失败：${error.message ?: "未知错误"}"
                    )
                }
            }
        }
    }

    fun testNotification() {
        if (!hasNotificationPermission()) {
            _state.update { it.copy(message = "通知权限未开启，无法发送测试通知") }
            return
        }
        val manager = app.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    DIAGNOSTIC_CHANNEL,
                    "诊断与测试",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val intent = Intent(app, com.example.focusreminder.ComposeShellActivity::class.java)
        val pending = android.app.PendingIntent.getActivity(
            app,
            9,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, DIAGNOSTIC_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("FocusReminder 测试通知")
            .setContentText("如果你看到这条通知，则表示通知权限和渠道正常。")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(app).notify(NotificationIds.DAILY_SUMMARY + 10, notification)
            _state.update { it.copy(message = "测试通知已发送") }
        }.onFailure { error ->
            _state.update { it.copy(message = "发送失败：${error.message}") }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun setDraftCaptureEnabled(enabled: Boolean) {
        container.notificationDraftRepository.setCaptureEnabled(enabled)
        _state.update { it.copy(draftCaptureEnabled = enabled) }
        if (enabled && !isNotificationListenerEnabled()) {
            _state.update { it.copy(message = "请先在系统设置中开启 FocusReminder 的通知监听权限") }
        }
    }

    fun createTestDraft() {
        viewModelScope.launch {
            val repository = container.notificationDraftRepository
            val text = "微信支付凭证：向测试商户付款 ¥12.34"
            val draftId = repository.matchAndCreateDraft(
                packageName = NotificationDraftRepository.WECHAT_PACKAGE,
                title = "微信支付",
                text = text,
                postedAt = System.currentTimeMillis(),
                bypassEnabled = true
            )
            if (draftId != null) {
                DraftNotifications.post(app, draftId, text)
                _state.update { it.copy(message = "测试草稿已生成，请到记账页查看") }
            } else {
                _state.update { it.copy(message = "测试草稿未生成，请检查内置规则") }
            }
            refresh()
        }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun appVersion(): String = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun defaultName(prefix: String, extension: String): String {
        val stamp = Instant.now()
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return "$prefix-$stamp.$extension"
    }

    private fun readTextLimited(input: java.io.InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_RESTORE_BYTES) error("备份文件过大")
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val DIAGNOSTIC_CHANNEL = "diagnostics"
        private const val MAX_RESTORE_BYTES = 50L * 1024 * 1024
    }
}
