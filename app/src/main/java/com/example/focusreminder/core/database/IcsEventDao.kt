package com.example.focusreminder.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IcsEventDao {

    @Query("SELECT * FROM ics_event ORDER BY startAt")
    fun observeAll(): Flow<List<IcsEventEntity>>

    @Query("SELECT * FROM ics_event")
    suspend fun loadAll(): List<IcsEventEntity>

    @Query("SELECT COUNT(*) FROM ics_event")
    suspend fun count(): Int

    @Insert
    suspend fun insertAll(events: List<IcsEventEntity>)

    @Query("DELETE FROM ics_event")
    suspend fun deleteAll()

    /** v2.9.14：课程详情弹窗里改强提醒开关/底色（按主键定点更新）。 */
    @Query(
        "UPDATE ics_event SET strongReminderEnabled = :enabled, strongReminderColor = :colorHex WHERE id = :id"
    )
    suspend fun updateStrongReminder(id: Long, enabled: Boolean, colorHex: String?)

    /** v2.9.14 按名管理：存量课程一次性全开（装机后首个启动执行一次）。 */
    @Query("UPDATE ics_event SET strongReminderEnabled = 1")
    suspend fun enableAllStrongReminder()
}
