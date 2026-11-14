package com.example.focusreminder.widget

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDate

/**
 * 今日总览卡快照缓存：provideGlance 每次全量 load() 后落盘，胶囊切换路径
 * 直接用快照渲染、不重查 Room（Room 冷查询是切换 2-3s 延迟的大头）。
 * 快照按天失效：跨天返回 null，走全量加载兜底（0 点闹钟会主动重建）。
 * 系统可随时清 cacheDir，读失败同样走兜底，不影响正确性。
 */
object WidgetSnapshotCache {
    private const val TAG = "WidgetOverview"
    private const val FILE_NAME = "widget_overview_snapshot.bin"

    fun save(context: Context, data: TodayOverviewData) {
        val appContext = context.applicationContext
        runCatching {
            val file = File(appContext.cacheDir, FILE_NAME)
            val tmp = File(appContext.cacheDir, "$FILE_NAME.tmp")
            ObjectOutputStream(FileOutputStream(tmp).buffered()).use { out ->
                out.writeLong(LocalDate.now().toEpochDay())
                out.writeObject(data)
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) Log.w(TAG, "snapshot rename failed")
            }
        }.onFailure { Log.w(TAG, "snapshot save failed", it) }
    }

    /** 当日有效快照；不存在/损坏/跨天返回 null（调用方走全量加载兜底）。 */
    fun load(context: Context): TodayOverviewData? {
        val appContext = context.applicationContext
        val file = File(appContext.cacheDir, FILE_NAME)
        if (!file.exists()) return null
        return runCatching {
            ObjectInputStream(FileInputStream(file).buffered()).use { input ->
                val day = input.readLong()
                val data = input.readObject() as TodayOverviewData
                if (day == LocalDate.now().toEpochDay()) data else null
            }
        }.onFailure { Log.w(TAG, "snapshot load failed", it) }
            .getOrNull()
    }
}
