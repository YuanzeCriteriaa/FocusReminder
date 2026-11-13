package com.example.focusreminder.calendar.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.example.focusreminder.core.database.FocusBookDatabase
import com.example.focusreminder.core.database.IcsEventDao
import com.example.focusreminder.core.database.IcsEventEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class IcsImportResult(
    val fileName: String,
    val total: Int
)

/**
 * Outlook .ics 日历：手动导入（SAF），按 UID 幂等合并（每次导入以该文件为准整体替换，
 * 无重复行）；数据不进备份 ZIP，恢复后重新导入即可。
 */
class IcsRepository(
    private val context: Context,
    private val database: FocusBookDatabase,
    private val dao: IcsEventDao
) {

    val events: Flow<List<IcsEventEntity>> = dao.observeAll()

    suspend fun count(): Int = dao.count()

    suspend fun clear() {
        dao.deleteAll()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    suspend fun importFromUri(uri: Uri): IcsImportResult = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val parsed = context.contentResolver.openInputStream(uri)?.use { input ->
            IcsEngine.parse(input, zone)
        } ?: error("无法读取所选文件")
        database.withTransaction {
            dao.deleteAll()
            dao.insertAll(parsed.events)
        }
        val name = displayName(uri)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_IMPORT_AT, System.currentTimeMillis())
            .putString(KEY_LAST_IMPORT_NAME, name)
            .apply()
        IcsImportResult(fileName = name, total = parsed.events.size)
    }

    /** 「文件名 · M 月 d 日 HH:mm」，从未导入过返回 null。 */
    fun lastImportLabel(): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = prefs.getLong(KEY_LAST_IMPORT_AT, 0L)
        if (at == 0L) return null
        val name = prefs.getString(KEY_LAST_IMPORT_NAME, "") ?: ""
        val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("M 月 d 日 HH:mm", Locale.getDefault()))
        return listOf(name, time).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** [windowStart, windowEnd) 内展开的全部实例（含"闲"事件，由调用方过滤）。 */
    suspend fun occurrencesBetween(
        windowStart: Long,
        windowEnd: Long
    ): List<IcsEngine.IcsOccurrence> = withContext(Dispatchers.Default) {
        val all = dao.loadAll()
        IcsEngine.expand(all, windowStart, windowEnd, ZoneId.systemDefault())
    }

    suspend fun findConflicts(startAt: Long, endAt: Long): List<IcsEngine.IcsOccurrence> {
        if (endAt <= startAt) return emptyList()
        return IcsEngine.findConflicts(occurrencesBetween(startAt, endAt), startAt, endAt)
    }

    suspend fun findConflictsForInstants(
        instants: List<Long>
    ): List<IcsEngine.IcsOccurrence> {
        if (instants.isEmpty()) return emptyList()
        val window = occurrencesBetween(instants.min(), instants.max() + 1)
        return IcsEngine.findConflictsForInstants(window, instants)
    }

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: "calendar.ics"

    private companion object {
        const val PREFS = "ics_calendar"
        const val KEY_LAST_IMPORT_AT = "last_import_at"
        const val KEY_LAST_IMPORT_NAME = "last_import_name"
    }
}
