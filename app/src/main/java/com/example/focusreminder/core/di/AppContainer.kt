package com.example.focusreminder.core.di

import android.content.Context
import androidx.room.InvalidationTracker
import androidx.room.Room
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
import com.example.focusreminder.core.database.TodoDao
import com.example.focusreminder.todo.data.TodoRepository
import com.example.focusreminder.focus.data.FocusRuleRepository
import com.example.focusreminder.focus.data.FocusStatsRepository
import com.example.focusreminder.focus.data.V1Migration
import com.example.focusreminder.focus.preset.FocusPresetManager
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import com.example.focusreminder.widget.TodayOverviewWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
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
            MIGRATION_12_13
        ).build()
    }

    val todoRepository: TodoRepository by lazy {
        TodoRepository(appContext, database.todoDao())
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

    val bookkeepingRepository: BookkeepingRepository by lazy {
        BookkeepingRepository(
            database = database,
            accountDao = database.bookAccountDao(),
            categoryDao = database.bookCategoryDao(),
            transactionDao = database.bookTransactionDao(),
            budgetDao = database.bookBudgetDao(),
            importBatchDao = database.bookImportBatchDao()
        )
    }

    val calendarRepository: CalendarRepository by lazy {
        CalendarRepository(
            context = appContext,
            database = database,
            eventDao = database.calendarEventDao(),
            taskDao = database.calendarTaskDao(),
            reminderDao = database.calendarReminderDao(),
            categoryDao = database.calendarCategoryDao()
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
        IcsRepository(appContext, database, database.icsEventDao())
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

    /**
     * v2.9.6 今日总览卡：监听卡片用到的 5 张表，任一变更（手工记账/导入/OCR/
     * 待办增删改/日程导入）去抖 1.5s 后整卡重绘。日期翻页与「进行中」状态由
     * 系统 updatePeriodMillis（30 分钟）兜底刷新。
     */
    fun registerWidgetRefresh() {
        val signal = MutableSharedFlow<Unit>(
            extraBufferCapacity = 8,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        appScope.launch {
            signal.collectLatest {
                delay(1_500)
                runCatching { TodayOverviewWidget().updateAll(appContext) }
            }
        }
        database.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer(
                "book_transaction",
                "todo",
                "calendar_event",
                "calendar_task",
                "ics_event"
            ) {
                override fun onInvalidated(tables: Set<String>) {
                    signal.tryEmit(Unit)
                }
            }
        )
    }
}
