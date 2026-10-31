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
        FocusMonthlyAggEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class FocusBookDatabase : RoomDatabase() {
    abstract fun focusRuleDao(): FocusRuleDao
    abstract fun focusStatsDao(): FocusStatsDao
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
