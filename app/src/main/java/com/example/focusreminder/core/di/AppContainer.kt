package com.example.focusreminder.core.di

import android.content.Context
import androidx.room.Room
import com.example.focusreminder.core.database.FocusBookDatabase

/**
 * 手动依赖注入容器。阶段 0 只提供数据库，
 * 后续按阶段加入 DataStore、Repository 与 UseCase。
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val database: FocusBookDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            FocusBookDatabase::class.java,
            "focusbook.db"
        ).build()
    }
}
