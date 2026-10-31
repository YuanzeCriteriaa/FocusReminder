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
        BookBudgetEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class FocusBookDatabase : RoomDatabase() {
    abstract fun focusRuleDao(): FocusRuleDao
    abstract fun focusStatsDao(): FocusStatsDao
    abstract fun bookAccountDao(): BookAccountDao
    abstract fun bookCategoryDao(): BookCategoryDao
    abstract fun bookTransactionDao(): BookTransactionDao
    abstract fun bookBudgetDao(): BookBudgetDao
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

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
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
