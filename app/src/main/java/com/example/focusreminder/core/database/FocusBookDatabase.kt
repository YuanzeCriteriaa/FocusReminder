package com.example.focusreminder.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [FocusRuleEntity::class],
    version = 1,
    exportSchema = false
)
abstract class FocusBookDatabase : RoomDatabase() {
    abstract fun focusRuleDao(): FocusRuleDao
}
