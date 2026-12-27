package com.example.focusreminder.core.di

import android.content.Context
import androidx.room.InvalidationTracker
import androidx.room.Room
import androidx.room.withTransaction
import com.example.focusreminder.ai.AiConfigStore
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.ai.AiImageStore
import com.example.focusreminder.ai.AiPromptContextBundle
import com.example.focusreminder.ai.AiSessionRepository
import com.example.focusreminder.ai.ContextSnapshotBuilder
import com.example.focusreminder.ai.FocusChainProposalHandler
import com.example.focusreminder.ai.FocusCheckinGoalProposalHandler
import com.example.focusreminder.ai.FocusContextSnapshotBuilder
import com.example.focusreminder.ai.FocusPrepareProposalHandler
import com.example.focusreminder.ai.FocusSessionProposalHandler
import com.example.focusreminder.ai.LedgerProposalHandler
import com.example.focusreminder.ai.OpenAiCompatibleClient
import com.example.focusreminder.ai.ProposalRegistry
import com.example.focusreminder.ai.ScheduleProposalHandler
import com.example.focusreminder.ai.TodoProposalHandler
import com.example.focusreminder.bookkeeping.data.BookkeepingRepository
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.IcsRepository
import com.example.focusreminder.calendar.data.ReminderRepository
import com.example.focusreminder.core.backup.BackupRepository
import com.example.focusreminder.core.database.FocusBookDatabase
import com.example.focusreminder.core.database.MIGRATION_1_2
import com.example.focusreminder.core.database.MIGRATION_2_3
import com.example.focusreminder.core.database.MIGRATION_3_4
import com.example.focusreminder.core.database.MIGRATION_4_5
import com.example.focusreminder.core.database.MIGRATION_5_6
import com.example.focusreminder.core.database.MIGRATION_6_7
import com.example.focusreminder.core.database.MIGRATION_7_8
import com.example.focusreminder.core.database.MIGRATION_8_9
import com.example.focusreminder.core.database.MIGRATION_9_10
import com.example.focusreminder.core.database.MIGRATION_10_11
import com.example.focusreminder.core.database.MIGRATION_11_12
import com.example.focusreminder.core.database.MIGRATION_12_13
import com.example.focusreminder.core.database.MIGRATION_13_14
import com.example.focusreminder.core.database.MIGRATION_14_15
import com.example.focusreminder.core.database.MIGRATION_15_16
import com.example.focusreminder.core.database.MIGRATION_16_17
import com.example.focusreminder.core.database.MIGRATION_17_18
import com.example.focusreminder.core.database.MIGRATION_18_19
import com.example.focusreminder.core.database.MIGRATION_19_20
import com.example.focusreminder.core.database.MIGRATION_20_21
import com.example.focusreminder.core.database.MIGRATION_21_22
import com.example.focusreminder.core.database.TodoDao
import com.example.focusreminder.todo.data.TodoRepository
import com.example.focusreminder.focus.data.FocusRuleRepository
import com.example.focusreminder.focus.data.FocusStatsRepository
import com.example.focusreminder.focus.data.V1Migration
import com.example.focusreminder.focus.preset.FocusPresetManager
import com.example.focusreminder.focus.preset.TimetableFocusScheduler
import com.example.focusreminder.focustimer.data.FocusTimerController
import com.example.focusreminder.focustimer.data.FocusTimerRepository
import com.example.focusreminder.focustimer.data.FocusTimerStore
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import com.example.focusreminder.widget.QuickCheckInWidget
import com.example.focusreminder.widget.TodaySummaryWidget
import com.example.focusreminder.widget.TodayTimetableWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 手动依赖注入容器。阶段 1 提供数据库、规则仓库和迁移，
 * 后续按阶段加入 DataStore、统计与记账仓库。
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: FocusBookDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            FocusBookDatabase::class.java,
            "focusbook.db"
        ).addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22
        ).build()
    }

    val todoRepository: TodoRepository by lazy {
        TodoRepository(appContext, database.todoDao())
    }

    val assignmentRepository: com.example.focusreminder.assignment.data.AssignmentRepository by lazy {
        com.example.focusreminder.assignment.data.AssignmentRepository(
            appContext,
            database.assignmentDao()
        ) { database.calendarTaskDao().loadAll() }
    }

    val canvasImportManager: com.example.focusreminder.todo.canvas.CanvasImportManager by lazy {
        com.example.focusreminder.todo.canvas.CanvasImportManager(appContext, assignmentRepository)
    }

    val focusRuleRepository: FocusRuleRepository by lazy {
        FocusRuleRepository(database.focusRuleDao())
    }

    val focusPresetManager: FocusPresetManager by lazy {
        FocusPresetManager(appContext, focusRuleRepository)
    }

    val focusStatsRepository: FocusStatsRepository by lazy {
        FocusStatsRepository(appContext, database.focusStatsDao())
    }

    val focusTimerStore: FocusTimerStore by lazy {
        FocusTimerStore(appContext)
    }

    val focusTimerRepository: FocusTimerRepository by lazy {
        FocusTimerRepository(
            sessionDao = database.focusTimerSessionDao(),
            chainDao = database.focusChainDao(),
            database = database
        )
    }

    val focusTimerController: FocusTimerController by lazy {
        FocusTimerController(
            context = appContext,
            appScope = appScope,
            store = focusTimerStore,
            repository = focusTimerRepository,
            presetManager = focusPresetManager,
            todoRepository = todoRepository,
            assignmentRepository = assignmentRepository,
            calendarRepository = calendarRepository
        )
    }

    val bookkeepingAttachmentStore: com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore by lazy {
        com.example.focusreminder.bookkeeping.attachments.BookkeepingAttachmentStore(
            appContext,
            database.bookTransactionAttachmentDao()
        )
    }

    val bookkeepingRepository: BookkeepingRepository by lazy {
        BookkeepingRepository(
            database = database,
            accountDao = database.bookAccountDao(),
            categoryDao = database.bookCategoryDao(),
            transactionDao = database.bookTransactionDao(),
            budgetDao = database.bookBudgetDao(),
            importBatchDao = database.bookImportBatchDao(),
            attachmentStore = bookkeepingAttachmentStore
        )
    }

    val calendarRepository: CalendarRepository by lazy {
        CalendarRepository(
            context = appContext,
            database = database,
            eventDao = database.calendarEventDao(),
            taskDao = database.calendarTaskDao(),
            reminderDao = database.calendarReminderDao(),
            categoryDao = database.calendarCategoryDao(),
            onTasksChanged = { assignmentRepository.refreshSummary() },
            onEventsChanged = { scheduleStrongReconcileDebounced() }
        )
    }

    val reminderRepository: ReminderRepository by lazy {
        ReminderRepository(
            context = appContext,
            itemDao = database.reminderItemDao(),
            occurrenceDao = database.reminderOccurrenceDao()
        )
    }

    val icsRepository: IcsRepository by lazy {
        IcsRepository(
            appContext,
            database,
            database.icsEventDao(),
            onEventsChanged = { scheduleStrongReconcileDebounced() }
        )
    }

    /** v2.9.14：强提醒链式调度（课程/非重复日程的大卡生命周期托管）。 */
    val strongReminderScheduler: com.example.focusreminder.core.strongreminder.StrongReminderScheduler
        get() = com.example.focusreminder.core.strongreminder.StrongReminderScheduler

    /**
     * v2.9.14：强提醒链的重跑去抖——批量写多条同名条目时每行都会回调，
     * 去抖合并成一轮 reconcile，避免并发轮次用中间状态互相撤卡。
     */
    private var strongReconcileDebounce: kotlinx.coroutines.Job? = null

    fun scheduleStrongReconcileDebounced() {
        strongReconcileDebounce?.cancel()
        strongReconcileDebounce = appScope.launch {
            kotlinx.coroutines.delay(500)
            runCatching { strongReminderScheduler.reconcileAndSchedule(appContext) }
        }
    }

    val v1Migration: V1Migration by lazy {
        V1Migration(appContext, database.focusRuleDao(), focusRuleRepository)
    }

    val backupRepository: BackupRepository by lazy {
        BackupRepository(appContext, database)
    }

    val notificationDraftRepository: NotificationDraftRepository by lazy {
        NotificationDraftRepository(
            context = appContext,
            database = database,
            ruleDao = database.notificationRuleDao(),
            draftDao = database.paymentDraftDao(),
            transactionDao = database.bookTransactionDao(),
            accountDao = database.bookAccountDao(),
            categoryDao = database.bookCategoryDao()
        )
    }

    // ===== 独立 AI 助手底层地基（v2.13.0）=====

    val aiConfigStore: AiConfigStore by lazy {
        AiConfigStore(appContext)
    }

    val aiImageStore: AiImageStore by lazy {
        AiImageStore(appContext)
    }

    val openAiClient: OpenAiCompatibleClient by lazy {
        OpenAiCompatibleClient()
    }

    val proposalRegistry: ProposalRegistry by lazy {
        ProposalRegistry(
            handlers = listOf(
                LedgerProposalHandler.fromRepository(bookkeepingRepository),
                ScheduleProposalHandler.fromRepositories(
                    context = appContext,
                    calendarRepository = calendarRepository,
                    icsRepository = icsRepository
                ),
                TodoProposalHandler.fromRepository(
                    context = appContext,
                    todoRepository = todoRepository
                ),
                FocusSessionProposalHandler.fromRepository(focusTimerRepository),
                FocusCheckinGoalProposalHandler.fromRepository(focusTimerRepository),
                FocusChainProposalHandler.fromRepository(focusTimerRepository),
                FocusPrepareProposalHandler.fromController(
                    controller = focusTimerController,
                    repository = focusTimerRepository
                )
            ),
            transactionRunner = { block -> database.withTransaction { block() } }
        )
    }

    val aiSessionRepository: AiSessionRepository by lazy {
        AiSessionRepository(
            sessionDao = database.aiSessionDao(),
            messageDao = database.aiMessageDao(),
            proposalRegistry = proposalRegistry,
            applicationScope = appScope,
            loadConfig = { aiConfigStore.loadConfig() },
            buildContextBundle = { contextModule, nowMillis ->
                val windowStart = nowMillis - 30L * 24L * 60L * 60L * 1000L
                val transactions = bookkeepingRepository.loadTransactions(windowStart, nowMillis + 86_400_000L)
                val events = calendarRepository.allEvents()
                val todos = todoRepository.loadAll()
                val accounts = bookkeepingRepository.loadAccounts().filter { !it.archived }.map { it.name }
                val categories = bookkeepingRepository.loadCategories().filter { !it.archived }.map { it.name }
                val focusContextBlock = if (contextModule == AiContextTab.FOCUS) {
                    runCatching {
                        val focusWindowStart = nowMillis - 90L * 24L * 60L * 60L * 1000L
                        FocusContextSnapshotBuilder.build(
                            config = focusTimerController.config.value,
                            runtime = focusTimerController.runtime.value,
                            chains = focusTimerRepository.loadAllChains(),
                            goals = focusTimerRepository.loadAllCheckinGoals(),
                            sessions = focusTimerRepository.loadSessionsBetween(
                                focusWindowStart,
                                nowMillis + 86_400_000L
                            ),
                            nowMillis = nowMillis
                        )
                    }.getOrDefault("")
                } else {
                    ""
                }
                val snapshot = ContextSnapshotBuilder.build(
                    activeTab = contextModule,
                    nowMillis = nowMillis,
                    transactions = transactions,
                    events = events,
                    todos = todos,
                    focusContextBlock = focusContextBlock
                )
                AiPromptContextBundle(
                    snapshot = snapshot,
                    accountNames = accounts,
                    categoryNames = categories
                )
            },
            streamChatExecutor = { config, systemPrompt, turns, onDelta ->
                openAiClient.streamChat(
                    config = config,
                    systemPrompt = systemPrompt,
                    turns = turns,
                    onDelta = onDelta
                )
            },
            loadImageDataUri = { fileName -> aiImageStore.readAsBase64DataUri(fileName) },
            recognizeImageOcr = { fileName -> aiImageStore.recognizeTextOffline(fileName) },
            deleteImageFiles = { fileNames -> aiImageStore.deleteFiles(fileNames) },
            transactionRunner = { block -> database.withTransaction { block() } }
        )
    }

    private val widgetRefreshLock = object : Any() {}

    @Volatile
    private var widgetRefreshRegistered = false

    @Volatile
    private var timetableFocusRegistered = false

    /**
     * 桌面小组件自动刷新：B 卡听 book_category（分类增删改/归档）、C 今日安排卡
     * 听 ics_event + calendar_event/calendar_task/reminder_item/reminder_occurrence/
     * todo/assignment（v2.9.10 五类事项合并后，任一类增删改都刷）、D 摘要卡听
     * book_transaction + focus_segment（记账写入/专注段落落库），去抖 1.5s 后
     * updateAll。配置保存各自手动刷新，不经过这里；C 卡另由精确闹钟
     * （0 点/事项边界）+ 30min updatePeriodMillis 兜底（D 卡跨天清零搭同一闹钟链）。
     */
    fun registerWidgetRefresh() {
        synchronized(widgetRefreshLock) {
            if (widgetRefreshRegistered) return
            widgetRefreshRegistered = true
            val signal = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
            database.invalidationTracker.addObserver(
                object : InvalidationTracker.Observer(
                    "book_category", "ics_event", "book_transaction", "focus_segment",
                    "calendar_event", "calendar_task", "reminder_item",
                    "reminder_occurrence", "todo", "assignment"
                ) {
                    override fun onInvalidated(tables: Set<String>) {
                        signal.tryEmit(Unit)
                    }
                }
            )
            appScope.launch {
                signal.collectLatest {
                    kotlinx.coroutines.delay(1_500)
                    runCatching { QuickCheckInWidget().updateAll(appContext) }
                    runCatching { TodayTimetableWidget().updateAll(appContext) }
                    runCatching { TodaySummaryWidget().updateAll(appContext) }
                }
            }
        }
    }

    /**
     * 课表联动专注（v2.9.7）：听 ics_event 表（导入/重导/清空课表），
     * 去抖 500ms 后对账重排边界闹钟链——新导入的课立刻生效。
     */
    fun registerTimetableFocusRefresh() {
        synchronized(widgetRefreshLock) {
            if (timetableFocusRegistered) return
            timetableFocusRegistered = true
            val signal = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
            database.invalidationTracker.addObserver(
                object : InvalidationTracker.Observer("ics_event") {
                    override fun onInvalidated(tables: Set<String>) {
                        signal.tryEmit(Unit)
                    }
                }
            )
            appScope.launch {
                signal.collectLatest {
                    kotlinx.coroutines.delay(500)
                    runCatching { TimetableFocusScheduler.reconcileAndSchedule(appContext) }
                }
            }
        }
    }
}
