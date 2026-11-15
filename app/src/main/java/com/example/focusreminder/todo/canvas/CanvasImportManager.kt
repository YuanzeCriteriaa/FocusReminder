package com.example.focusreminder.todo.canvas

import android.content.Context
import com.example.focusreminder.todo.data.TodoRepository

/**
 * 课程作业导入（v2.9.8）：串起 配置 → Canvas API → 对账 → 落库为代办。
 * 落地复用 TodoRepository.save()：自带精确闹钟调度 + 强提醒常驻通知，
 * 更新路径按 id 覆盖、保留用户已勾选的完成状态（见 CanvasImportLogic.buildPlan）。
 * 仅在用户手动点「导入作业」时执行，无后台自动同步。
 */
class CanvasImportManager(
    private val context: Context,
    private val todoRepository: TodoRepository
) {

    data class ImportResult(val total: Int, val added: Int, val updated: Int) {
        fun summary(): String = "新增 $added · 更新 $updated"
    }

    /** @throws CanvasApiClient.CanvasApiException 网络/HTTP 错误（message 可直接展示） */
    suspend fun import(): ImportResult {
        val config = CanvasImportConfig.load(context)
        if (!config.configured) {
            throw CanvasApiClient.CanvasApiException("请先在下方填写 Canvas API 密钥")
        }
        val assignments = CanvasApiClient().fetchAssignments(config.baseUrl, config.token)
        val now = System.currentTimeMillis()
        val plan = CanvasImportLogic.buildPlan(
            assignments = assignments,
            existing = todoRepository.loadAll(),
            notifyStrong = config.notifyStrong,
            now = now
        )
        plan.inserts.forEach { todoRepository.save(it) }
        plan.updates.forEach { todoRepository.save(it) }
        val result = ImportResult(plan.total, plan.inserts.size, plan.updates.size)
        CanvasImportConfig.markImported(context, result.summary())
        return result
    }
}
