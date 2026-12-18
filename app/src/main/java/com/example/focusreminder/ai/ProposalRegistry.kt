package com.example.focusreminder.ai

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 提案模块处理器协议：各业务模块（记账/日程/待办及未来新模块）实现此接口并向 [ProposalRegistry] 注册。
 */
interface ProposalHandler {
    /** 规范类型名（例如 "ledger" / "schedule" / "todo"）。 */
    val canonicalType: String

    /** 兼容的类型别名集合（均小写），例如 "transaction" / "calendar_event"。 */
    val supportedTypes: Set<String>

    /** 13A 本地校验（日程撞车、精确闹钟权限、字段合法性等）。 */
    suspend fun validate(item: ProposalItem): ProposalValidationResult

    /** 4A 执行写入并返回业务引用（含 update 场景下的修改前快照）。 */
    suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef

    /** 10A 方案 A：按业务 ID 事务回滚（create 删除记录与闹钟，update 恢复旧快照）。 */
    suspend fun rollback(ref: CommittedProposalRef)

    /** 10A 锁灰卡右上角「去查看 ›」跳转目标解析。 */
    fun resolveDestination(ref: CommittedProposalRef): ProposalDestination
}

/**
 * 提案注册中心：
 * - 首期注册记账/日程/待办三模块 Handler；
 * - 未知 type 自动降级（标记不可写入并产出提示警示，绝不崩溃或误写入）；
 * - 13A 渲染 PENDING 卡片前本地并行校验所有条目；
 * - 4A / 10A 批量写入与事务回滚统一经可注入的 [transactionRunner] 执行。
 */
class ProposalRegistry(
    handlers: List<ProposalHandler>,
    private val transactionRunner: suspend (suspend () -> Any?) -> Any? = { block -> block() }
) {
    private val handlerByType: Map<String, ProposalHandler> = buildMap {
        handlers.forEach { handler ->
            put(handler.canonicalType.lowercase(), handler)
            handler.supportedTypes.forEach { alias ->
                put(alias.trim().lowercase(), handler)
            }
        }
    }

    fun resolveHandler(type: String): ProposalHandler? =
        handlerByType[type.trim().lowercase()]

    fun isSupportedType(type: String): Boolean = resolveHandler(type) != null

    /**
     * 13A 并行校验提案卡片中的所有条目。
     */
    suspend fun validateAll(items: List<ProposalItem>): Map<String, ProposalValidationResult> =
        coroutineScope {
            items.map { item ->
                async {
                    item.id to validateSingle(item)
                }
            }.awaitAll().toMap()
        }

    suspend fun validateSingle(item: ProposalItem): ProposalValidationResult {
        val handler = resolveHandler(item.type)
        if (handler == null) {
            return ProposalValidationResult(
                proposalId = item.id,
                warnings = listOf(
                    ProposalWarning(
                        code = ProposalWarning.CODE_UNKNOWN_TYPE,
                        message = "暂不支持自动写入的类型（${item.type}），已自动降级为仅查看",
                        severity = ProposalWarningSeverity.INFO
                    )
                ),
                canCommit = false
            )
        }
        return runCatching { handler.validate(item) }.getOrElse { err ->
            ProposalValidationResult(
                proposalId = item.id,
                warnings = listOf(
                    ProposalWarning(
                        code = ProposalWarning.CODE_INVALID_FIELD,
                        message = err.message ?: "本地校验异常",
                        severity = ProposalWarningSeverity.ERROR
                    )
                ),
                canCommit = false
            )
        }
    }

    /**
     * 4A 批量事务写入所有已勾选且支持写入的提案。
     * 若中途某项失败，自动逆序回滚本批已执行项并向上抛出异常（配合 Room 事务原子回滚）。
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun commitSelected(
        items: List<ProposalItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CommittedProposalRef> {
        val selected = items.filter { it.selected }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("请至少勾选一项要写入的内容")
        }

        val supported = selected.filter { isSupportedType(it.type) }
        if (supported.isEmpty()) {
            throw IllegalArgumentException("所选条目均为当前版本暂不支持自动写入的类型")
        }

        val refs = transactionRunner {
            val committed = mutableListOf<CommittedProposalRef>()
            try {
                for (item in supported) {
                    val handler = resolveHandler(item.type)
                        ?: throw IllegalStateException("未注册处理器: ${item.type}")
                    committed += handler.commit(item, nowMillis)
                }
                committed.toList()
            } catch (e: Throwable) {
                // 对已触发的闹钟/通知等非 DB 副作用做逆序补偿，再抛出以触发 DB 事务回滚
                committed.asReversed().forEach { ref ->
                    runCatching { resolveHandler(ref.type)?.rollback(ref) }
                }
                throw e
            }
        } as List<CommittedProposalRef>
        return refs
    }

    /**
     * 10A 方案 A：按业务 ID 事务回滚所有已写入项（逆序执行）。
     */
    suspend fun rollbackAll(refs: List<CommittedProposalRef>) {
        if (refs.isEmpty()) return
        transactionRunner {
            refs.asReversed().forEach { ref ->
                val handler = resolveHandler(ref.type)
                    ?: throw IllegalStateException("无法回滚未知类型: ${ref.type}")
                handler.rollback(ref)
            }
        }
    }

    /**
     * 10A 解析锁灰卡右上角「去查看 ›」的主跳转目标（取首条写入记录的模块与日期）。
     */
    fun resolvePrimaryDestination(refs: List<CommittedProposalRef>): ProposalDestination? {
        val primary = refs.firstOrNull() ?: return null
        val handler = resolveHandler(primary.type)
        if (handler != null) {
            return handler.resolveDestination(primary)
        }
        return ProposalDestination(
            route = primary.moduleRoute,
            dateIso = primary.targetDateIso
        )
    }
}
