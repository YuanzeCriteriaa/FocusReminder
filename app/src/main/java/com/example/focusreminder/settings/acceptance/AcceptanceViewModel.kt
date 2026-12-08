package com.example.focusreminder.settings.acceptance

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.Manifest
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.bookkeeping.notify.DailySummaryConfig
import com.example.focusreminder.calendar.data.CalendarReminderScheduler
import com.example.focusreminder.core.di.AppContainer
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.strongreminder.StrongCardSpec
import com.example.focusreminder.core.strongreminder.StrongReminderCard
import com.example.focusreminder.core.strongreminder.StrongReminderConfig
import com.example.focusreminder.core.strongreminder.StrongReminderNotification
import com.example.focusreminder.core.strongreminder.StrongReminderScheduler
import com.example.focusreminder.core.strongreminder.StrongTtsService
import com.example.focusreminder.focus.service.HealthCheckReceiver
import com.example.focusreminder.notifications.DraftNotifications
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import com.example.focusreminder.todo.canvas.CanvasAutoImportScheduler
import com.example.focusreminder.todo.canvas.CanvasImportConfig
import com.example.focusreminder.widget.QuickCheckInWidget
import com.example.focusreminder.widget.TodaySummaryWidget
import com.example.focusreminder.widget.TodayTimetableWidget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 验收助手页面 UI 状态。 */
data class AcceptanceUiState(
    val state: AcceptanceStateChecker.AcceptanceState? = null,
    val smoke: AcceptancePrefs.SmokeReport? = null,
    val lastSeenVersionCode: Long = 0,
    val checkedByCode: Map<Long, Set<String>> = emptyMap(),
    /** 弹窗打开时的已勾快照：会话内打勾不触发「已勾项收起」，退出重进后才生效（v2.9.19）。 */
    val initiallyDone: Map<Long, Set<String>> = emptyMap(),
    val triggerResults: Map<String, String> = emptyMap(),
    /** 上次一键验收摘要（v2.9.19）。 */
    val oneClickResult: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val pendingExport: AcceptanceViewModel.PendingReport? = null,
)

/**
 * 验收助手（v2.9.16）ViewModel：
 * - refresh() 采集装机状态快照（版本/DB/权限/渠道/周期任务/下一提醒/条数）；
 * - runTrigger() 按 AcceptanceConfig 的触发器 id 分发，结果记入 Prefs；
 * - 导出 = 复制到剪贴板 + SAF 存文件（Markdown 报告由 AcceptanceStateChecker 纯函数生成）。
 * Android 侧采集集中在 [AcceptanceSelfCheck]（启动自检共用同一套）。
 */
class AcceptanceViewModel(application: Application) : AndroidViewModel(application) {

    data class PendingReport(val fileName: String, val text: String)

    private val app: Context = application.applicationContext
    private val container: AppContainer = (application as FocusBookApplication).container

    private val _ui = MutableStateFlow(
        AcceptanceUiState(
            smoke = AcceptancePrefs.smokeReport(app),
            lastSeenVersionCode = AcceptancePrefs.lastSeenVersionCode(app),
            oneClickResult = AcceptancePrefs.oneClickResult(app),
        )
    )
    val ui: StateFlow<AcceptanceUiState> = _ui.asStateFlow()

    init {
        refresh()
    }

    /** 弹窗打开时快照已勾集合（决定哪些条目以紧凑行渲染）；会话内不再更新，退出重进才生效。 */
    fun beginSession() {
        val snapshot = AcceptanceConfig.checklists.associate { c ->
            c.versionCode to AcceptancePrefs.checkedIds(app, c.versionCode)
        }
        _ui.update { it.copy(initiallyDone = snapshot) }
    }

    fun refresh() {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) { collectState() }
            _ui.update {
                it.copy(
                    state = snapshot,
                    smoke = AcceptancePrefs.smokeReport(app),
                    lastSeenVersionCode = AcceptancePrefs.lastSeenVersionCode(app),
                    checkedByCode = AcceptanceConfig.checklists.associate { c ->
                        c.versionCode to AcceptancePrefs.checkedIds(app, c.versionCode)
                    },
                    triggerResults = AcceptanceConfig.current.triggers.mapNotNull { t ->
                        AcceptancePrefs.triggerResult(app, t.id)?.let { r -> t.id to r }
                    }.toMap(),
                )
            }
        }
    }

    /** 清单条目打勾/取消（仅 MANUAL 项由界面调用）。 */
    fun toggleItem(versionCode: Long, itemId: String) {
        val wasChecked = AcceptancePrefs.isChecked(app, versionCode, itemId)
        AcceptancePrefs.setChecked(app, versionCode, itemId, !wasChecked)
        _ui.update { st ->
            val updated = (st.checkedByCode[versionCode] ?: emptySet()).let { set ->
                if (wasChecked) set - itemId else set + itemId
            }
            st.copy(checkedByCode = st.checkedByCode + (versionCode to updated))
        }
    }

    // ===== 触发器分发 =====

    fun runTrigger(triggerId: String) {
        if (_ui.value.busy) return
        runTriggerJob(triggerId) { triggerBody(triggerId) }
    }

    /** 一键验收与手动点击共用的触发器正文：纯执行并返回结果文本（分发与 AcceptanceConfig 常量对齐）。 */
    private suspend fun triggerBody(triggerId: String): String = when (triggerId) {
        AcceptanceConfig.TRIGGER_TEST_NOTIFICATION -> {
            if (!hasNotificationPermission()) {
                "通知权限未开启，无法发送测试通知"
            } else {
                val manager = app.getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_DIAGNOSTIC,
                            "诊断与测试",
                            NotificationManager.IMPORTANCE_DEFAULT
                        )
                    )
                }
                val intent = Intent(app, com.example.focusreminder.ComposeShellActivity::class.java)
                val pending = PendingIntent.getActivity(
                    app,
                    9,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(app, CHANNEL_DIAGNOSTIC)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("FocusBook 测试通知")
                    .setContentText("如果你看到这条通知，通知权限和渠道工作正常。")
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(app)
                    .notify(NotificationIds.DAILY_SUMMARY + 10, notification)
                "测试通知已发送（diagnostics 渠道）"
            }
        }

        AcceptanceConfig.TRIGGER_TEST_DRAFT -> {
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
                "测试草稿已生成（book_draft 渠道），请到记账页查看"
            } else {
                "测试草稿未生成，请检查内置规则"
            }
        }

        AcceptanceConfig.TRIGGER_CANVAS_RUN_ONCE -> {
            CanvasAutoImportScheduler.runOnceNow(app)
            "已提交单轮测试任务（结果走通知；23 点后夜间窗口只跳过不拉取）"
        }

        AcceptanceConfig.TRIGGER_CANVAS_FULL_IMPORT -> {
            val r = container.canvasImportManager.import()
            "导入完成（共 ${r.total} 个未截止作业）：${r.summary()}"
        }

        AcceptanceConfig.TRIGGER_STRONG_DEMO -> {
            val now = System.currentTimeMillis()
            val spec = StrongCardSpec(
                type = StrongReminderCard.TYPE_REMINDER,
                typeCode = StrongReminderCard.typeCode(StrongReminderCard.TYPE_REMINDER),
                itemId = -1L,
                occurrenceKey = -1L,
                headline = "强提醒试弹",
                subtitle = "验收助手",
                statusLine = "这是一张验收试弹大卡，确认样式后划掉即可",
                cornerText = AcceptanceStateChecker.clock(now),
                colorHex = null,
                route = "",
                showFocusButton = false,
                showDoneButton = false,
                ttsText = "强提醒试播",
                silent = false
            )
            StrongReminderNotification.post(app, spec, ongoing = false)
            "强提醒试弹已发（strong_reminder 渠道，不影响真实提醒）"
        }

        AcceptanceConfig.TRIGGER_STRONG_TTS -> {
            if (!StrongReminderConfig.load(app).ttsEnabled) {
                "TTS 总开关未开（设置 → 强提醒 → 语音播报）"
            } else {
                StrongTtsService.speakFromAlarm(app, "强提醒试播：这是一条验收测试语音。")
                "已请求播报（走闹钟流；免扰时段默认静音）"
            }
        }

        AcceptanceConfig.TRIGGER_HEALTH_CHECK -> {
            HealthCheckReceiver.runCheck(app)
            "健康检查已执行（结果走 monitor_health 通知；App 在前台时跳过补发）"
        }

        AcceptanceConfig.TRIGGER_WIDGET_REFRESH -> {
            QuickCheckInWidget().updateAll(app)
            TodayTimetableWidget().updateAll(app)
            TodaySummaryWidget().updateAll(app)
            "桌面三卡已刷新"
        }

        else -> "未知触发器：$triggerId"
    }

    private fun runTriggerJob(triggerId: String, block: suspend () -> String) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val result = runCatching { withContext(Dispatchers.IO) { block() } }
                .getOrElse { "失败：${it.message ?: "未知错误"}" }
            finishTrigger(triggerId, result)
        }
    }

    private fun finishTrigger(triggerId: String, result: String) {
        AcceptancePrefs.setTriggerResult(app, triggerId, result)
        _ui.update { st ->
            st.copy(
                busy = false,
                message = result,
                triggerResults = st.triggerResults + (triggerId to (AcceptancePrefs.triggerResult(app, triggerId) ?: result)),
            )
        }
    }

    // ===== 更新自检（手动重跑） =====

    fun rerunSelfCheck() {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val report = runCatching {
                withContext(Dispatchers.IO) { AcceptanceSelfCheck.runSmoke(app, container) }
            }.getOrElse {
                AcceptancePrefs.SmokeReport(
                    System.currentTimeMillis(), 0,
                    listOf("自检执行失败：${it.message ?: "未知错误"}")
                )
            }
            AcceptancePrefs.saveSmokeReport(app, report)
            AcceptancePrefs.markVersionSeen(app, currentVersionCode())
            _ui.update { it.copy(busy = false, message = "自检完成：${report.summaryLine()}") }
            refresh()
        }
    }

    // ===== 一键验收（v2.9.19，B 档） =====

    /**
     * 一键跑完机器能做的部分：更新自检（smoke）→ 串行执行安全触发器（各隔 1 秒，避免通知互顶）
     * → 生成报告自动进剪贴板 → 汇总存 Prefs。强提醒试弹/TTS 属感官打扰，不进一键流程（oneClickSafe = false）。
     * 状态自检 PASS ≠ 行为验收通过：自动项与人工项在汇总里分开计数。
     */
    fun runOneClickAcceptance() {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = "一键验收：采集中…") }
            val snapshot = withContext(Dispatchers.IO) { collectState() }

            val smoke = runCatching {
                withContext(Dispatchers.IO) { AcceptanceSelfCheck.runSmoke(app, container) }
            }.getOrElse {
                AcceptancePrefs.SmokeReport(
                    System.currentTimeMillis(), 0,
                    listOf("自检执行失败：${it.message ?: "未知错误"}")
                )
            }
            AcceptancePrefs.saveSmokeReport(app, smoke)
            AcceptancePrefs.markVersionSeen(app, currentVersionCode())
            _ui.update { it.copy(state = snapshot, smoke = smoke) }

            val safeIds = AcceptanceConfig.oneClickTriggerIds
            var failedCount = 0
            safeIds.forEachIndexed { index, id ->
                if (index > 0) delay(1_000)
                val result = runCatching { withContext(Dispatchers.IO) { triggerBody(id) } }
                    .getOrElse { "失败：${it.message ?: "未知错误"}" }
                if (result.startsWith("失败：")) failedCount++
                AcceptancePrefs.setTriggerResult(app, id, result)
                _ui.update { st ->
                    st.copy(
                        triggerResults = st.triggerResults +
                            (id to (AcceptancePrefs.triggerResult(app, id) ?: result)),
                        message = "一键验收 ${index + 1}/${safeIds.size}：$result",
                    )
                }
            }

            val checked = AcceptanceConfig.checklists.associate { c ->
                c.versionCode to AcceptancePrefs.checkedIds(app, c.versionCode)
            }
            val triggerResults = AcceptanceConfig.current.triggers.mapNotNull { t ->
                AcceptancePrefs.triggerResult(app, t.id)?.let { r -> t.id to r }
            }.toMap()
            val report = AcceptanceStateChecker.buildReport(
                state = snapshot,
                smoke = smoke,
                checkedByCode = checked,
                triggerResults = triggerResults,
                now = System.currentTimeMillis(),
            )
            withContext(Dispatchers.IO) {
                val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("时账验收报告", report))
            }

            val autoItems = AcceptanceConfig.current.items.filter { it.kind == CheckKind.AUTO }
            val autoPass = autoItems.count {
                AcceptanceStateChecker.runAutoCheck(it.autoCheckerId, snapshot).result ==
                    AcceptanceStateChecker.AutoResult.PASS
            }
            val manualTotal = AcceptanceConfig.current.items.count { it.kind == CheckKind.MANUAL }
            val manualDone = checked[AcceptanceConfig.current.versionCode]?.size ?: 0
            val summary = "自检 ${smoke.summaryLine()} · 自动项 $autoPass/${autoItems.size} · " +
                "触发器 ${safeIds.size - failedCount}/${safeIds.size} · " +
                "人工 $manualDone/$manualTotal（剩 ${manualTotal - manualDone} 项待勾）"
            AcceptancePrefs.saveOneClickResult(app, summary)
            _ui.update {
                it.copy(
                    busy = false,
                    message = "一键验收完成：$summary · 报告已复制到剪贴板（${report.length} 字）",
                    checkedByCode = checked,
                    oneClickResult = AcceptancePrefs.oneClickResult(app),
                )
            }
        }
    }

    // ===== 导出 =====

    /** 复制 Markdown 报告到剪贴板。 */
    fun copyReportToClipboard() {
        viewModelScope.launch(Dispatchers.IO) {
            val text = buildReportText() ?: return@launch
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("时账验收报告", text))
            _ui.update { it.copy(message = "报告已复制到剪贴板（${text.length} 字）") }
        }
    }

    /** 请求 SAF 存文件：生成报告并挂起 pendingExport，等界面 CreateDocument 返回 uri。 */
    fun prepareExport() {
        viewModelScope.launch(Dispatchers.IO) {
            val text = buildReportText() ?: return@launch
            val stamp = Instant.now().atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
            _ui.update {
                it.copy(pendingExport = PendingReport("验收报告-$stamp.md", text))
            }
        }
    }

    fun writeExport(uri: Uri) {
        val report = _ui.value.pendingExport ?: return
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(report.text.toByteArray(Charsets.UTF_8))
                    } ?: error("无法写入所选位置")
                }
            }
            _ui.update {
                it.copy(
                    pendingExport = null,
                    message = if (result.isSuccess) "已保存 ${report.fileName}"
                    else "保存失败：${result.exceptionOrNull()?.message ?: "未知错误"}",
                )
            }
        }
    }

    fun cancelExport() {
        _ui.update { it.copy(pendingExport = null) }
    }

    fun clearMessage() {
        _ui.update { it.copy(message = null) }
    }

    // ===== 私有采集 =====

    private suspend fun collectState(): AcceptanceStateChecker.AcceptanceState {
        val now = System.currentTimeMillis()
        val info = app.packageManager.getPackageInfo(app.packageName, 0)

        var dbOpenOk = false
        var dbVersion: Int? = null
        runCatching { container.database.openHelper.readableDatabase.version }
            .onSuccess { dbOpenOk = true; dbVersion = it }

        val permissions = AcceptanceStateChecker.PermissionSnapshot(
            exactAlarm = CalendarReminderScheduler.canScheduleExact(app),
            accessibility = MonitorAccessibilityService.isEnabled(app),
            postNotification = hasNotificationPermission(),
            listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(app)
                .contains(app.packageName),
            batteryIgnored = app.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(app.packageName) ?: false,
        )

        val existing = app.getSystemService(NotificationManager::class.java)
            ?.notificationChannels?.map { it.id }?.toSet() ?: emptySet()
        val channels = AcceptanceStateChecker.channelExpectations.map { (id, label) ->
            AcceptanceStateChecker.ChannelStatus(id, label, id in existing)
        }

        val workers = AcceptanceSelfCheck.gatherWorkerStatuses(app)
        val strong = AcceptanceSelfCheck.gatherStrong(app, container, now)

        // 下一提醒：按模块查库合并取最近 3 个（App 未用 setAlarmClock，系统侧查不到，此为近似值）
        val lines = buildList {
            container.database.reminderOccurrenceDao().loadPending()
                .minByOrNull { it.scheduledAt }?.let { occ ->
                    add(
                        AcceptanceStateChecker.NextReminderLine(
                            "定时提醒",
                            container.database.reminderItemDao().findById(occ.reminderId)?.title,
                            occ.scheduledAt,
                        )
                    )
                }
            container.database.todoDao().loadActive().minByOrNull { it.startAt }?.let {
                add(AcceptanceStateChecker.NextReminderLine("待办", it.title, it.startAt))
            }
            container.database.assignmentDao().loadAll()
                .filter { it.completedAt == null }
                .minByOrNull { it.dueAt }?.let {
                    add(AcceptanceStateChecker.NextReminderLine("作业", it.title, it.dueAt))
                }
            container.database.calendarEventDao().upcoming(now).firstOrNull()?.let {
                add(AcceptanceStateChecker.NextReminderLine("日程", it.title, it.startAt))
            }
            container.database.calendarTaskDao().upcoming(now).firstOrNull()?.let {
                add(AcceptanceStateChecker.NextReminderLine("日历任务", it.title, it.dueAt))
            }
            if (strong.enabledCount > 0) {
                strong.nextAt?.let {
                    add(AcceptanceStateChecker.NextReminderLine("强提醒大卡", null, it))
                }
            }
        }.filter { (it.at ?: 0L) > now }
            .sortedBy { it.at ?: Long.MAX_VALUE }
            .take(3)

        // 逐项 runCatching：单表读失败不拖垮整份快照（runCatching 是内联块，允许挂起调用）
        val daoCounts: List<Pair<String, Int>> = listOf(
            runCatching { "专注规则" to container.database.focusRuleDao().count() },
            runCatching { "流水" to container.database.bookTransactionDao().count() },
            runCatching { "日程" to container.database.calendarEventDao().count() },
            runCatching { "截止" to container.database.calendarTaskDao().count() },
            runCatching { "待办" to container.database.todoDao().countActive() },
            runCatching { "作业" to container.database.assignmentDao().loadAll().size },
            runCatching { "课表" to container.database.icsEventDao().count() },
        ).mapNotNull { it.getOrNull() }

        return AcceptanceStateChecker.AcceptanceState(
            versionName = info.versionName ?: "",
            versionCode = info.longVersionCode,
            dbOpenOk = dbOpenOk,
            dbVersion = dbVersion,
            permissions = permissions,
            channels = channels,
            workers = workers,
            nextReminders = lines,
            strongEnabledCount = strong.enabledCount,
            nextStrongTriggerAt = strong.nextAt,
            daoCounts = daoCounts,
        )
    }

    private suspend fun buildReportText(): String? {
        val snapshot = _ui.value
        val state = snapshot.state ?: withContext(Dispatchers.IO) { collectState() }
        return AcceptanceStateChecker.buildReport(
            state = state,
            smoke = snapshot.smoke ?: AcceptancePrefs.smokeReport(app),
            checkedByCode = snapshot.checkedByCode.ifEmpty {
                AcceptanceConfig.checklists.associate { c ->
                    c.versionCode to AcceptancePrefs.checkedIds(app, c.versionCode)
                }
            },
            triggerResults = snapshot.triggerResults.ifEmpty {
                AcceptanceConfig.current.triggers.mapNotNull { t ->
                    AcceptancePrefs.triggerResult(app, t.id)?.let { r -> t.id to r }
                }.toMap()
            },
            now = System.currentTimeMillis(),
        )
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun currentVersionCode(): Long =
        runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
        }.getOrDefault(0L)

    private companion object {
        const val CHANNEL_DIAGNOSTIC = "diagnostics"
    }
}

/**
 * 共享采集器 + 启动自检：
 * - gatherWorkerStatuses / gatherStrong 同时被 ViewModel.refresh 与 smoke 套件使用；
 * - [maybeRunAfterUpgrade] 在覆盖安装/首装后的首次启动里延迟 8s 跑只读 smoke，
 *   不阻塞启动、零通知副作用，结果只进 Prefs（横幅 + 报告共用）。
 */
object AcceptanceSelfCheck {

    data class StrongSummary(val enabledCount: Int, val nextAt: Long?)

    /** 两个周期任务的注册状态（按各自配置开关判定期望；ColorOS force-stop 后 enqueued ≠ 会执行）。 */
    suspend fun gatherWorkerStatuses(context: Context): List<AcceptanceStateChecker.WorkerStatus> {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull()
            ?: return emptyList()
        val canvasEnabled = CanvasImportConfig.load(context).autoEnabled
        val dailyEnabled = DailySummaryConfig.load(context).enabled
        return listOf(
            AcceptanceStateChecker.WorkerStatus(
                "canvas_auto_import",
                if (!canvasEnabled) "已停用（配置关闭）" else queryState(wm, "canvas_auto_import"),
            ),
            AcceptanceStateChecker.WorkerStatus(
                "daily_bookkeeping_summary",
                if (!dailyEnabled) "已停用（配置关闭）" else queryState(wm, "daily_bookkeeping_summary"),
            ),
        )
    }

    // 同步取：调用方已在 IO 线程，ListenableFuture.get 带 5s 超时兜底
    // （2.12 的 ktx await 对该重载不可用，索性不走协程桥接）。
    private fun queryState(wm: WorkManager, name: String): String? =
        runCatching {
            wm.getWorkInfosForUniqueWork(name)
                .get(5, TimeUnit.SECONDS)
                .firstOrNull()?.state?.name
        }.getOrNull()

    /** 强提醒链摘要：复用调度器的 collectTrackedItems 管线（internal，单模块可直调）。 */
    suspend fun gatherStrong(
        context: Context,
        container: AppContainer,
        now: Long,
    ): StrongSummary = runCatching {
        val config = StrongReminderConfig.load(context)
        val items = StrongReminderScheduler.collectTrackedItems(context, container, config, now)
        val next = if (items.isEmpty()) null
        else StrongReminderScheduler.nextTriggerAt(items, now, nextMidnight(now))
        StrongSummary(items.size, next)
    }.getOrDefault(StrongSummary(0, null))

    fun nextMidnight(now: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** 覆盖安装/首装判定 → 延迟自检。放在 Application 启动协程尾部调用。 */
    fun maybeRunAfterUpgrade(application: FocusBookApplication) {
        val current = runCatching {
            application.packageManager.getPackageInfo(application.packageName, 0).longVersionCode
        }.getOrDefault(0L)
        if (!AcceptanceStateChecker.needsSelfCheck(
                AcceptancePrefs.lastSeenVersionCode(application), current
            )
        ) return
        application.container.appScope.launch {
            delay(8_000)
            val report = runSmoke(application, application.container)
            AcceptancePrefs.saveSmokeReport(application, report)
            AcceptancePrefs.markVersionSeen(application, current)
        }
    }

    /** 只读 smoke 套件：DB 打开+版本、核心 DAO 读取、周期任务（按开关）、强提醒链。权限只记录不判 fail。 */
    suspend fun runSmoke(
        context: Context,
        container: AppContainer,
    ): AcceptancePrefs.SmokeReport {
        val now = System.currentTimeMillis()
        val checks = mutableListOf<Pair<String, String?>>()

        checks += "数据库" to runCatching {
            val v = container.database.openHelper.readableDatabase.version
            if (v != AcceptanceStateChecker.EXPECTED_DB_VERSION) {
                "user_version=$v，期望 ${AcceptanceStateChecker.EXPECTED_DB_VERSION}"
            } else null
        }.getOrElse { "打不开：${it.message ?: "未知错误"}" }

        checks += "核心 DAO 读取" to runCatching {
            container.database.focusRuleDao().count()
            container.database.bookTransactionDao().count()
            container.database.todoDao().countActive()
            null
        }.getOrElse { it.message ?: "读取失败" }

        val workers = gatherWorkerStatuses(context)
        val unregistered = workers.filter { it.state == null }.map { it.name }
        checks += "周期任务" to
            (if (unregistered.isEmpty()) null else "未注册：${unregistered.joinToString()}")

        val strong = gatherStrong(context, container, now)
        checks += "强提醒链" to when {
            strong.enabledCount == 0 -> null // 未启用不强求
            strong.nextAt == null -> "有 ${strong.enabledCount} 条启用但无下次触发点"
            else -> null
        }

        return AcceptanceStateChecker.mergeSmokeResults(checks, System.currentTimeMillis())
    }
}
