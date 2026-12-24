package com.example.focusreminder.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FocusRuleEntity::class,
        FocusSegmentEntity::class,
        FocusDailyUsageEntity::class,
        FocusMonthlyAggEntity::class,
        BookAccountEntity::class,
        BookCategoryEntity::class,
        BookTransactionEntity::class,
        BookTransactionAttachmentEntity::class,
        BookBudgetEntity::class,
        BookImportBatchEntity::class,
        CalendarCategoryEntity::class,
        CalendarEventEntity::class,
        CalendarTaskEntity::class,
        CalendarReminderEntity::class,
        CalendarExceptionEntity::class,
        CalendarCompletionLogEntity::class,
        CalendarTagEntity::class,
        CalendarEventTagCrossRef::class,
        CalendarTaskTagCrossRef::class,
        ReminderItemEntity::class,
        ReminderOccurrenceEntity::class,
        NotificationRuleEntity::class,
        PaymentDraftEntity::class,
        TodoEntity::class,
        IcsEventEntity::class,
        AssignmentEntity::class,
        AiSessionEntity::class,
        AiMessageEntity::class,
        FocusTimerSessionEntity::class,
        FocusChainEntity::class,
        FocusChainNodeEntity::class,
        FocusChainPrecedentEntity::class,
        FocusCheckinGoalEntity::class
    ],
    version = 22,
    exportSchema = false
)
abstract class FocusBookDatabase : RoomDatabase() {
    abstract fun focusRuleDao(): FocusRuleDao
    abstract fun focusStatsDao(): FocusStatsDao
    abstract fun bookAccountDao(): BookAccountDao
    abstract fun bookCategoryDao(): BookCategoryDao
    abstract fun bookTransactionDao(): BookTransactionDao
    abstract fun bookTransactionAttachmentDao(): BookTransactionAttachmentDao
    abstract fun bookBudgetDao(): BookBudgetDao
    abstract fun bookImportBatchDao(): BookImportBatchDao
    abstract fun calendarEventDao(): CalendarEventDao
    abstract fun calendarTaskDao(): CalendarTaskDao
    abstract fun calendarReminderDao(): CalendarReminderDao
    abstract fun calendarCategoryDao(): CalendarCategoryDao
    abstract fun calendarCompletionLogDao(): CalendarCompletionLogDao
    abstract fun reminderItemDao(): ReminderItemDao
    abstract fun reminderOccurrenceDao(): ReminderOccurrenceDao
    abstract fun notificationRuleDao(): NotificationRuleDao
    abstract fun paymentDraftDao(): PaymentDraftDao
    abstract fun todoDao(): TodoDao
    abstract fun icsEventDao(): IcsEventDao
    abstract fun assignmentDao(): AssignmentDao
    abstract fun aiSessionDao(): AiSessionDao
    abstract fun aiMessageDao(): AiMessageDao
    abstract fun focusTimerSessionDao(): FocusTimerSessionDao
    abstract fun focusChainDao(): FocusChainDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_segment (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                ruleId INTEGER,
                packageName TEXT NOT NULL,
                startAt INTEGER NOT NULL,
                endAt INTEGER NOT NULL,
                durationMillis INTEGER NOT NULL,
                source TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_segment_ruleId ON focus_segment (ruleId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_segment_packageName ON focus_segment (packageName)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_segment_startAt ON focus_segment (startAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_segment_source ON focus_segment (source)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_daily_usage (
                date TEXT NOT NULL,
                packageName TEXT NOT NULL,
                totalMillis INTEGER NOT NULL,
                source TEXT NOT NULL,
                updatedAt INTEGER NOT NULL,
                PRIMARY KEY(date, packageName)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_daily_usage_date ON focus_daily_usage (date)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_monthly_agg (
                yearMonth TEXT NOT NULL,
                packageName TEXT NOT NULL,
                totalMillis INTEGER NOT NULL,
                sessionCount INTEGER NOT NULL,
                source TEXT NOT NULL,
                PRIMARY KEY(yearMonth, packageName)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_account (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                icon TEXT,
                sortOrder INTEGER NOT NULL,
                archived INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_account_name ON book_account (name)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_account_syncId ON book_account (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_category (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                kind TEXT NOT NULL,
                parentId INTEGER,
                icon TEXT,
                color TEXT,
                sortOrder INTEGER NOT NULL,
                builtIn INTEGER NOT NULL,
                archived INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_category_kind ON book_category (kind)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_category_parentId ON book_category (parentId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_category_syncId ON book_category (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_transaction (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                type TEXT NOT NULL,
                amountCents INTEGER NOT NULL,
                occurredAt INTEGER NOT NULL,
                accountId INTEGER,
                toAccountId INTEGER,
                categoryId INTEGER,
                merchant TEXT NOT NULL,
                description TEXT,
                note TEXT,
                source TEXT NOT NULL,
                externalId TEXT,
                merchantOrderNo TEXT,
                dedupKey TEXT NOT NULL,
                importBatchId INTEGER,
                refundOfTransactionId INTEGER,
                matchStatus TEXT NOT NULL,
                rawJson TEXT,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_type ON book_transaction (type)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_occurredAt ON book_transaction (occurredAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_accountId ON book_transaction (accountId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_categoryId ON book_transaction (categoryId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_merchant ON book_transaction (merchant)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_merchantOrderNo ON book_transaction (merchantOrderNo)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_importBatchId ON book_transaction (importBatchId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_refundOfTransactionId ON book_transaction (refundOfTransactionId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_transaction_matchStatus ON book_transaction (matchStatus)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_transaction_dedupKey ON book_transaction (dedupKey)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_transaction_syncId ON book_transaction (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_budget (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                scopeType TEXT NOT NULL,
                categoryId INTEGER,
                monthlyLimitCents INTEGER NOT NULL,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_book_budget_categoryId ON book_budget (categoryId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_book_budget_syncId ON book_budget (syncId)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_category (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                color TEXT,
                builtIn INTEGER NOT NULL,
                sortOrder INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_category_syncId ON calendar_category (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_event (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                allDay INTEGER NOT NULL,
                startAt INTEGER NOT NULL,
                endAt INTEGER NOT NULL,
                startDate TEXT,
                endDate TEXT,
                timeZoneId TEXT NOT NULL,
                location TEXT,
                notes TEXT,
                categoryId INTEGER,
                color TEXT,
                recurrenceFrequency TEXT,
                recurrenceInterval INTEGER NOT NULL,
                recurrenceWeekdays TEXT,
                recurrenceDayOfMonth INTEGER,
                recurrenceMonth INTEGER,
                recurrenceUntil INTEGER,
                recurrenceCount INTEGER,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_event_categoryId ON calendar_event (categoryId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_event_startAt ON calendar_event (startAt)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_event_syncId ON calendar_event (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_task (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                allDay INTEGER NOT NULL,
                dueAt INTEGER,
                dueDate TEXT,
                priority TEXT NOT NULL,
                completedAt INTEGER,
                categoryId INTEGER,
                notes TEXT,
                recurrenceFrequency TEXT,
                recurrenceInterval INTEGER NOT NULL,
                recurrenceWeekdays TEXT,
                recurrenceDayOfMonth INTEGER,
                recurrenceMonth INTEGER,
                recurrenceUntil INTEGER,
                recurrenceCount INTEGER,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_task_categoryId ON calendar_task (categoryId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_task_dueAt ON calendar_task (dueAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_task_completedAt ON calendar_task (completedAt)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_task_syncId ON calendar_task (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_reminder (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                itemType TEXT NOT NULL,
                itemId INTEGER NOT NULL,
                offsetMinutes INTEGER NOT NULL,
                absoluteAt INTEGER,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_reminder_itemType_itemId ON calendar_reminder (itemType, itemId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_exception (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                eventId INTEGER NOT NULL,
                occurrenceStart INTEGER NOT NULL,
                type TEXT NOT NULL,
                overrideEventId INTEGER,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_exception_eventId_occurrenceStart ON calendar_exception (eventId, occurrenceStart)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_completion_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                taskId INTEGER NOT NULL,
                occurrenceDue INTEGER NOT NULL,
                status TEXT NOT NULL,
                completedAt INTEGER NOT NULL,
                note TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_completion_log_taskId_occurrenceDue ON calendar_completion_log (taskId, occurrenceDue)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_tag (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                color TEXT,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_tag_name ON calendar_tag (name)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_calendar_tag_syncId ON calendar_tag (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_event_tag (
                eventId INTEGER NOT NULL,
                tagId INTEGER NOT NULL,
                PRIMARY KEY(eventId, tagId)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_event_tag_tagId ON calendar_event_tag (tagId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_task_tag (
                taskId INTEGER NOT NULL,
                tagId INTEGER NOT NULL,
                PRIMARY KEY(taskId, tagId)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_task_tag_tagId ON calendar_task_tag (tagId)")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_import_batch (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                fileName TEXT NOT NULL,
                source TEXT NOT NULL,
                fileType TEXT NOT NULL,
                importedAt INTEGER NOT NULL,
                totalRows INTEGER NOT NULL,
                insertedCount INTEGER NOT NULL,
                duplicateCount INTEGER NOT NULL,
                skippedCount INTEGER NOT NULL,
                invalidCount INTEGER NOT NULL,
                expenseCents INTEGER NOT NULL,
                incomeCents INTEGER NOT NULL,
                undone INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_book_import_batch_importedAt " +
                "ON book_import_batch (importedAt)"
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notification_rule (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                packageName TEXT,
                senderKeyword TEXT,
                bodyKeyword TEXT,
                amountRegex TEXT,
                merchantRegex TEXT,
                typeHint TEXT NOT NULL,
                accountType TEXT,
                categoryName TEXT,
                priority INTEGER NOT NULL,
                enabled INTEGER NOT NULL,
                builtIn INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notification_rule_enabled ON notification_rule (enabled)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notification_rule_priority ON notification_rule (priority)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_notification_rule_syncId ON notification_rule (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS payment_draft (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                ruleId INTEGER,
                packageName TEXT NOT NULL,
                sender TEXT NOT NULL,
                rawText TEXT NOT NULL,
                typeHint TEXT NOT NULL,
                amountCents INTEGER NOT NULL,
                merchant TEXT NOT NULL,
                occurredAt INTEGER NOT NULL,
                accountType TEXT,
                categoryName TEXT,
                dedupKey TEXT NOT NULL,
                status TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payment_draft_createdAt ON payment_draft (createdAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payment_draft_status ON payment_draft (status)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_payment_draft_dedupKey ON payment_draft (dedupKey)")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE payment_draft ADD COLUMN note TEXT")
        db.execSQL("ALTER TABLE payment_draft ADD COLUMN edited INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN interventionMode TEXT")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN overlayTitle TEXT")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN overlayMessage TEXT")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN overlayLeaveText TEXT")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN overlayDelayText TEXT")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN overlayRestText TEXT")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN notificationSticky INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE focus_rule ADD COLUMN swipeSnoozeMinutes INTEGER NOT NULL DEFAULT 10")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reminder_item (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT,
                notes TEXT,
                dateMode TEXT NOT NULL,
                startDate TEXT NOT NULL,
                endDate TEXT,
                recurrenceType TEXT,
                recurrenceWeekdays TEXT,
                intervalValue INTEGER NOT NULL,
                timeMode TEXT NOT NULL,
                timeMinutes TEXT,
                intervalStartMinute INTEGER,
                intervalEndMinute INTEGER,
                intervalMinutes INTEGER,
                advanceMinutes INTEGER NOT NULL,
                snoozeMinutes INTEGER NOT NULL,
                maxSnooze INTEGER NOT NULL,
                dismissMode TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                syncId TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_item_enabled ON reminder_item (enabled)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_item_startDate ON reminder_item (startDate)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reminder_item_syncId ON reminder_item (syncId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reminder_occurrence (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                reminderId INTEGER NOT NULL,
                scheduledAt INTEGER NOT NULL,
                phase TEXT NOT NULL,
                status TEXT NOT NULL,
                repeatCount INTEGER NOT NULL,
                nextAlertAt INTEGER,
                lastAlertAt INTEGER,
                completedAt INTEGER,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_occurrence_reminderId ON reminder_occurrence (reminderId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_occurrence_scheduledAt ON reminder_occurrence (scheduledAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_occurrence_status ON reminder_occurrence (status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_occurrence_nextAlertAt ON reminder_occurrence (nextAlertAt)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_reminder_occurrence_reminderId_scheduledAt ON reminder_occurrence (reminderId, scheduledAt)")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS todo (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                notes TEXT,
                strategy TEXT NOT NULL,
                startAt INTEGER NOT NULL,
                endAt INTEGER,
                intervalCount INTEGER,
                intervalUnit TEXT,
                notifyMode TEXT NOT NULL,
                completedAt INTEGER,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE book_transaction ADD COLUMN suspectedDuplicate INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE book_transaction ADD COLUMN mealTag TEXT")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ics_event (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                uid TEXT NOT NULL,
                recurrenceIdAt INTEGER,
                sequence INTEGER NOT NULL,
                lastModified INTEGER,
                title TEXT NOT NULL,
                location TEXT,
                description TEXT,
                allDay INTEGER NOT NULL,
                startAt INTEGER NOT NULL,
                endAt INTEGER NOT NULL,
                timeZoneId TEXT NOT NULL,
                rrule TEXT,
                exDates TEXT,
                transparent INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_ics_event_uid ON ics_event (uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_ics_event_startAt ON ics_event (startAt)")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    // v2.9.8 课程作业导入：todo 增加外部唯一键（如 "canvas:<assignment_id>"）做重复导入去重
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE todo ADD COLUMN externalKey TEXT")
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    // v2.9.9 独立作业模块：新建 assignment 表，并把 v2.9.8 导入的 canvas 待办迁过来
    //（title/notes→course/startAt→dueAt，completedAt 完成状态保留），迁完删除对应待办。
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS assignment (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                course TEXT,
                dueAt INTEGER NOT NULL,
                completedAt INTEGER,
                externalKey TEXT,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        // 注意：不建额外索引——Room 按实体声明校验 schema，实体未声明索引时多建会校验失败
        db.execSQL(
            """
            INSERT INTO assignment (title, course, dueAt, completedAt, externalKey, createdAt, updatedAt)
            SELECT title, notes, startAt, completedAt, externalKey, createdAt, createdAt
            FROM todo WHERE externalKey LIKE 'canvas:%'
            """.trimIndent()
        )
        db.execSQL("DELETE FROM todo WHERE externalKey LIKE 'canvas:%'")
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    // v2.9.11 截止进常驻汇总：calendar_task 加开关列，旧数据默认 0（不进常驻）
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE calendar_task ADD COLUMN summaryEnabled INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    // v2.9.14 强提醒：四类条目（ICS 课程/日程/待办/提醒）各加强提醒开关与卡片底色，
    // 旧数据默认关/无色（ICS 导入时默认开，见 IcsRepository.importFromUri）
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE ics_event ADD COLUMN strongReminderEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE ics_event ADD COLUMN strongReminderColor TEXT")
        db.execSQL("ALTER TABLE calendar_event ADD COLUMN strongReminderEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE calendar_event ADD COLUMN strongReminderColor TEXT")
        db.execSQL("ALTER TABLE todo ADD COLUMN strongReminderEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE todo ADD COLUMN strongReminderColor TEXT")
        db.execSQL("ALTER TABLE reminder_item ADD COLUMN strongReminderEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE reminder_item ADD COLUMN strongReminderColor TEXT")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    // v2.9.17 记账附件：备注可挂图片/视频，文件存 filesDir/attachments/，表里只记文件名
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS book_transaction_attachment (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                transactionId INTEGER NOT NULL,
                fileName TEXT NOT NULL,
                kind TEXT NOT NULL,
                mime TEXT NOT NULL,
                sizeBytes INTEGER NOT NULL,
                displayOrder INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        // 实体声明了 Index("transactionId")，Room 校验要求迁移里建同名索引（同 ICS 迁移口径）
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_book_transaction_attachment_transactionId " +
                "ON book_transaction_attachment (transactionId)"
        )
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    // v2.13.0 独立 AI 助手全屏对话页：新增 ai_sessions 与 ai_messages 双表
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_sessions (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                context_module TEXT,
                reference_date TEXT,
                has_pending_proposals INTEGER NOT NULL,
                is_streaming INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_ai_sessions_updated_at " +
                "ON ai_sessions (updated_at)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_messages (
                id TEXT PRIMARY KEY NOT NULL,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                status TEXT NOT NULL,
                error_message TEXT,
                proposals_json TEXT,
                proposal_status TEXT,
                committed_refs_json TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_ai_messages_session_id " +
                "ON ai_messages (session_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_ai_messages_created_at " +
                "ON ai_messages (created_at)"
        )
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    // v2.14.0 AI 对话图片与本地 OCR：ai_messages 增加持久化图片文件名列表列
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE ai_messages ADD COLUMN image_file_names_json TEXT")
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    // v2.15.0 专注模块（每日打卡 + 专注链 + 自动监测）：新建 4 张表，索引严格与实体声明一致
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_timer_session (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                chainId INTEGER,
                checkinGoalIdsJson TEXT,
                trackType TEXT NOT NULL,
                mode TEXT NOT NULL,
                status TEXT NOT NULL,
                label TEXT,
                linkedType TEXT,
                linkedId INTEGER,
                linkedTitle TEXT,
                chainIndex INTEGER,
                chainBroken INTEGER NOT NULL,
                precedentReason TEXT,
                reflection TEXT,
                plannedDurationMillis INTEGER NOT NULL,
                actualDurationMillis INTEGER NOT NULL,
                startedAt INTEGER NOT NULL,
                endedAt INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_focus_timer_session_startedAt " +
                "ON focus_timer_session (startedAt)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_focus_timer_session_status " +
                "ON focus_timer_session (status)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_chain (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                tier TEXT NOT NULL,
                cue TEXT,
                defaultMode TEXT NOT NULL,
                defaultDurationMinutes INTEGER NOT NULL,
                checkinGoalIdsJson TEXT,
                mainCount INTEGER NOT NULL,
                mainMax INTEGER NOT NULL,
                auxCount INTEGER NOT NULL,
                auxMax INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_chain_precedent (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                chainId INTEGER NOT NULL,
                scope TEXT NOT NULL,
                reason TEXT NOT NULL,
                useCount INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_focus_chain_precedent_chainId " +
                "ON focus_chain_precedent (chainId)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_checkin_goal (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                dailyTargetMinutes INTEGER NOT NULL,
                sortOrder INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}


val MIGRATION_21_22 = object : Migration(21, 22) {
    // v2.18.0 专注链结构重做（单活跃链 + 导图节点表 + 叶子内嵌清单 + 纪律可选）
    // 按 3C 方案：清掉旧 focus_chain（保留 focus_timer_session、focus_chain_precedent 与 focus_checkin_goal），
    // 新建 focus_chain_node 表并仅建实体声明的唯一索引 index_focus_chain_node_chainId。
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE focus_chain ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
        db.execSQL("ALTER TABLE focus_chain ADD COLUMN archivedAt INTEGER")
        db.execSQL("ALTER TABLE focus_chain ADD COLUMN selectedNodeId INTEGER")
        db.execSQL("ALTER TABLE focus_chain ADD COLUMN strictDisciplineEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("DELETE FROM focus_chain")

        db.execSQL("ALTER TABLE focus_timer_session ADD COLUMN nodeId INTEGER")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS focus_chain_node (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                chainId INTEGER NOT NULL,
                parentId INTEGER,
                title TEXT NOT NULL,
                sortOrder INTEGER NOT NULL,
                completedAt INTEGER,
                checklistJson TEXT,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_focus_chain_node_chainId " +
                "ON focus_chain_node (chainId)"
        )
    }
}
