package com.example.focusreminder.todo.canvas

import android.content.Context
import com.example.focusreminder.assignment.data.AssignmentRepository

/**
 * 课程作业导入（v2.9.9）：串起 配置 → Canvas API → 对账 → 落库为独立「作业」模块。
 * 对账按 externalKey 保留完成状态（见 CanvasImportLogic.buildPlan）；
 * 落库后由 AssignmentRepository 自动刷新汇总常驻通知 + 排截止闹钟。
 * 调用方：设置页手动导入，或自动导入 Worker（CanvasAutoImportWorker）昼间每小时。
 */
class CanvasImportManager(
    private val context: Context,
    private val assignmentRepository: AssignmentRepository
) {

    data class ImportResult(val total: Int, val added: Int, val updated: Int) {
        fun summary(): String = "新增 $added · 更新 $updated"
    }

    /**
     * @param recordManualImport true = 手动/全量导入，写入手动「上次导入」摘要；
     *   false = 自动导入 Worker 复用，不覆写手动摘要（由 Worker 独立写 last_auto_*）。
     * @throws CanvasApiClient.CanvasApiException 网络/HTTP 错误（message 可直接展示）
     */
    suspend fun import(recordManualImport: Boolean = true): ImportResult {
        val config = CanvasImportConfig.load(context)
        if (!config.configured) {
            throw CanvasApiClient.CanvasApiException("请先在下方填写 Canvas API 密钥")
        }
        val assignments = CanvasApiClient().fetchAssignments(config.baseUrl, config.token)
        val now = System.currentTimeMillis()
        val plan = CanvasImportLogic.buildPlan(
            assignments = assignments,
            existing = assignmentRepository.loadAllWithCompleted(),
            now = now
        )
        plan.inserts.forEach { assignmentRepository.save(it) }
        plan.updates.forEach { assignmentRepository.save(it) }
        val result = ImportResult(plan.total, plan.inserts.size, plan.updates.size)
        if (recordManualImport) {
            CanvasImportConfig.markImported(context, result.summary())
        }
        return result
    }
}
