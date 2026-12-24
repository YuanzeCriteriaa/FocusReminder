package com.example.focusreminder.focustimer.data

import com.example.focusreminder.core.database.FocusChainNodeEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/** 节点视觉角色（按结构角色而非死深度值区分样式）。 */
enum class ChainNodeRole {
    ROOT,
    BRANCH,
    LEAF
}

/** 末端叶子内嵌步骤清单条目（v2.18.0 5D 方案）。 */
data class ChainChecklistItem(
    val id: String,
    val text: String,
    val done: Boolean = false,
    val sortOrder: Int = 0
)

/** 单个导图节点的聚合摘要（由纯逻辑层一次遍历构建）。 */
data class ChainNodeSummary(
    val entity: FocusChainNodeEntity,
    val depth: Int,
    val role: ChainNodeRole,
    val childIds: List<Long>,
    val checklist: List<ChainChecklistItem>,
    val checklistDone: Int,
    val checklistTotal: Int,
    val ownMillis: Long,
    val totalMillis: Long,
    val leafDone: Int,
    val leafTotal: Int,
    val isCompleted: Boolean,
    val canAddChild: Boolean
) {
    val id: Long get() = entity.id
    val parentId: Long? get() = entity.parentId
    val title: String get() = entity.title

    /** 末端可执行节点：无子节点即视为叶子（新建仅含根节点的链也可直接计时与建清单）。 */
    val isLeaf: Boolean get() = childIds.isEmpty()
    val isRoot: Boolean get() = parentId == null
    val isSubtreeCompleted: Boolean get() = isCompleted
    val allChecklistDone: Boolean get() = checklistTotal > 0 && checklistDone == checklistTotal
    val hasRetainedDataOnSplit: Boolean get() = ownMillis > 0L || checklistTotal > 0
}

/** 整棵专注链任务树的聚合快照。 */
data class ChainTreeSnapshot(
    val rootId: Long? = null,
    val nodesById: Map<Long, ChainNodeSummary> = emptyMap(),
    val orderedIds: List<Long> = emptyList(),
    val totalMillis: Long = 0L,
    val leafDone: Int = 0,
    val leafTotal: Int = 0,
    val allCompleted: Boolean = false,
    val hasAnyCompleted: Boolean = false
) {
    val root: ChainNodeSummary? get() = rootId?.let { nodesById[it] }
    val isEmpty: Boolean get() = rootId == null || nodesById.isEmpty()
}

/** 导图节点自动布局结果（单位 dp）。 */
data class MindmapNodeLayout(
    val nodeId: Long,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float
) {
    val centerXDp: Float get() = xDp + widthDp / 2f
    val centerYDp: Float get() = yDp + heightDp / 2f
    val rightXDp: Float get() = xDp + widthDp
}

/** 导图连线布局结果（单位 dp，起点父右侧中点 → 终点子左侧中点）。 */
data class MindmapEdgeLayout(
    val fromId: Long,
    val toId: Long,
    val startXDp: Float,
    val startYDp: Float,
    val endXDp: Float,
    val endYDp: Float,
    val completed: Boolean
)

/** 整棵导图画布布局结果（单位 dp）。 */
data class MindmapLayout(
    val nodes: List<MindmapNodeLayout> = emptyList(),
    val nodesById: Map<Long, MindmapNodeLayout> = emptyMap(),
    val edges: List<MindmapEdgeLayout> = emptyList(),
    val contentWidthDp: Float = 0f,
    val contentHeightDp: Float = 0f,
    /** 开启「隐藏已完成」且整棵树全员完成时为 true，仅保留根节点并叠加柔和引导卡。 */
    val allHiddenExceptRoot: Boolean = false
)

/**
 * 专注链导图纯逻辑层（v2.18.0，无 Android 依赖，供 JUnit 单测覆盖）：
 * - 4 层（含根）深度校验 + 代码层防环/50 层安全兜底；
 * - 耗时与叶子完成数向上汇总（已计时节点再拆子节点时原耗时保留在父节点汇总中）；
 * - 整支隐藏已完成、选中态自动修正、顺位推进与交接棒回想查找；
 * - 叶子内嵌步骤清单 JSON 编解码与 CRUD；
 * - 左→右自动平滑重排布局算法。
 */
object FocusChainTreeLogic {

    /** 5D 方案定稿：导图最大深度（含根节点），配合叶子内嵌清单实际可达 5 级。 */
    const val MAX_DEPTH = 4

    /** 代码层防环与防栈溢出安全阈值（不暴露给业务）。 */
    private const val SAFETY_MAX_DEPTH = 50

    const val ROOT_WIDTH_DP = 152f
    const val BRANCH_WIDTH_DP = 136f
    const val LEAF_WIDTH_DP = 148f
    const val ROOT_HEIGHT_DP = 58f
    const val BRANCH_HEIGHT_DP = 52f
    const val LEAF_HEIGHT_DP = 54f
    const val HORIZONTAL_GAP_DP = 44f
    const val VERTICAL_GAP_DP = 16f
    const val CANVAS_PADDING_DP = 28f

    private val gson = Gson()
    private val checklistListType = object : TypeToken<List<ChainChecklistItem>>() {}.type

    // ===== 清单编解码与操作 =====

    private fun safeStr(value: String?): String? = value

    fun parseChecklist(json: String?): List<ChainChecklistItem> {
        if (json.isNullOrBlank()) return emptyList()
        val raw = runCatching {
            gson.fromJson<List<ChainChecklistItem>>(json, checklistListType)
        }.getOrNull().orEmpty()
        return raw
            .mapIndexedNotNull { idx, item ->
                val text = safeStr(item.text)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
                val id = safeStr(item.id)?.trim()?.takeIf { it.isNotEmpty() } ?: "step_$idx"
                item.copy(id = id, text = text, sortOrder = item.sortOrder)
            }
            .sortedBy { it.sortOrder }
            .mapIndexed { idx, item -> item.copy(sortOrder = idx) }
    }

    fun encodeChecklist(items: List<ChainChecklistItem>): String? {
        val clean = items
            .mapNotNull { item ->
                val text = item.text.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val id = item.id.trim().ifBlank { UUID.randomUUID().toString() }
                item.copy(id = id, text = text)
            }
            .mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        if (clean.isEmpty()) return null
        return gson.toJson(clean)
    }

    fun newChecklistItem(text: String, sortOrder: Int, id: String = UUID.randomUUID().toString()): ChainChecklistItem =
        ChainChecklistItem(id = id, text = text.trim(), done = false, sortOrder = sortOrder)

    fun toggleChecklistItem(items: List<ChainChecklistItem>, itemId: String): List<ChainChecklistItem> =
        items.map { if (it.id == itemId) it.copy(done = !it.done) else it }

    fun updateChecklistItemText(items: List<ChainChecklistItem>, itemId: String, newText: String): List<ChainChecklistItem> {
        val clean = newText.trim()
        if (clean.isEmpty()) return items
        return items.map { if (it.id == itemId) it.copy(text = clean) else it }
    }

    fun removeChecklistItem(items: List<ChainChecklistItem>, itemId: String): List<ChainChecklistItem> =
        items.filterNot { it.id == itemId }.mapIndexed { idx, item -> item.copy(sortOrder = idx) }

    // ===== 树快照构建与汇总 =====

    fun buildTreeSnapshot(
        nodes: List<FocusChainNodeEntity>,
        sessions: List<FocusTimerSessionEntity>,
        chainId: Long? = null
    ): ChainTreeSnapshot {
        if (nodes.isEmpty()) return ChainTreeSnapshot()
        val byId = nodes.associateBy { it.id }
        val childrenByParent = linkedMapOf<Long?, MutableList<FocusChainNodeEntity>>()
        nodes.sortedWith(compareBy<FocusChainNodeEntity> { it.sortOrder }.thenBy { it.id })
            .forEach { node ->
                childrenByParent.getOrPut(node.parentId) { mutableListOf() }.add(node)
            }

        val rootEntity = childrenByParent[null]?.firstOrNull() ?: nodes.minByOrNull { it.id } ?: return ChainTreeSnapshot()

        val ownMillisByNode = mutableMapOf<Long, Long>()
        var orphanChainMillis = 0L
        sessions.forEach { s ->
            if (s.status != FocusTimerSessionEntity.STATUS_COMPLETED) return@forEach
            val nid = s.nodeId
            if (nid != null && nid in byId) {
                ownMillisByNode[nid] = (ownMillisByNode[nid] ?: 0L) + s.actualDurationMillis.coerceAtLeast(0L)
            } else if (chainId != null && s.chainId == chainId && nid == null) {
                orphanChainMillis += s.actualDurationMillis.coerceAtLeast(0L)
            }
        }

        val summaries = linkedMapOf<Long, ChainNodeSummary>()
        val orderedIds = mutableListOf<Long>()
        val visited = hashSetOf<Long>()

        fun visit(entity: FocusChainNodeEntity, depth: Int): ChainNodeSummary? {
            if (!visited.add(entity.id) || depth > SAFETY_MAX_DEPTH) return null
            orderedIds += entity.id
            val rawChildren = childrenByParent[entity.id].orEmpty()
            val childSummaries = rawChildren.mapNotNull { visit(it, depth + 1) }
            val checklist = parseChecklist(entity.checklistJson)
            val checklistDone = checklist.count { it.done }
            val ownMillis = ownMillisByNode[entity.id] ?: 0L
            val isLeaf = childSummaries.isEmpty()
            val role = when {
                entity.id == rootEntity.id -> ChainNodeRole.ROOT
                isLeaf -> ChainNodeRole.LEAF
                else -> ChainNodeRole.BRANCH
            }
            val totalMillis = ownMillis + childSummaries.sumOf { it.totalMillis }
            val leafDone = if (isLeaf) {
                if (entity.completedAt != null) 1 else 0
            } else {
                childSummaries.sumOf { it.leafDone }
            }
            val leafTotal = if (isLeaf) 1 else childSummaries.sumOf { it.leafTotal }
            val isCompleted = if (isLeaf) {
                entity.completedAt != null
            } else {
                leafTotal > 0 && leafDone == leafTotal
            }
            val summary = ChainNodeSummary(
                entity = entity,
                depth = depth,
                role = role,
                childIds = childSummaries.map { it.id },
                checklist = checklist,
                checklistDone = checklistDone,
                checklistTotal = checklist.size,
                ownMillis = ownMillis,
                totalMillis = totalMillis,
                leafDone = leafDone,
                leafTotal = leafTotal,
                isCompleted = isCompleted,
                canAddChild = depth < MAX_DEPTH
            )
            summaries[entity.id] = summary
            return summary
        }

        val rootSummary = visit(rootEntity, 1) ?: return ChainTreeSnapshot()
        val hasAnyCompleted = summaries.values.any { it.isLeaf && it.isCompleted }
        return ChainTreeSnapshot(
            rootId = rootSummary.id,
            nodesById = summaries,
            orderedIds = orderedIds,
            totalMillis = rootSummary.totalMillis + orphanChainMillis,
            leafDone = rootSummary.leafDone,
            leafTotal = rootSummary.leafTotal,
            allCompleted = rootSummary.leafTotal > 0 && rootSummary.leafDone == rootSummary.leafTotal,
            hasAnyCompleted = hasAnyCompleted
        )
    }

    /** 校验是否允许在指定父节点下新增子节点（4 层含根上限）。 */
    fun canAddChildTo(snapshot: ChainTreeSnapshot, parentId: Long): Boolean =
        snapshot.nodesById[parentId]?.canAddChild == true

    /** 校验是否允许新增同级节点（根节点不可建同级）。 */
    fun canAddSiblingOf(snapshot: ChainTreeSnapshot, nodeId: Long): Boolean {
        val node = snapshot.nodesById[nodeId] ?: return false
        return node.parentId != null && node.depth <= MAX_DEPTH
    }

    /** 收集指定节点及其全部后代 ID（用于删除子树；带 visited 防环）。 */
    fun collectSubtreeIds(nodes: List<FocusChainNodeEntity>, rootNodeId: Long): List<Long> {
        val childrenByParent = nodes.groupBy { it.parentId }
        val result = mutableListOf<Long>()
        val stack = ArrayDeque<Long>()
        val visited = hashSetOf<Long>()
        stack.addLast(rootNodeId)
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            if (!visited.add(id)) continue
            result += id
            childrenByParent[id].orEmpty().forEach { stack.addLast(it.id) }
        }
        return result
    }

    /** 检查节点是否处于被隐藏状态（自身或任意祖先已整支完成）。 */
    fun isNodeHidden(snapshot: ChainTreeSnapshot, nodeId: Long, hideCompleted: Boolean): Boolean {
        if (!hideCompleted) return false
        if (snapshot.allCompleted && nodeId == snapshot.rootId) return false
        var cursor: ChainNodeSummary? = snapshot.nodesById[nodeId] ?: return true
        var guard = 0
        while (cursor != null && guard++ < SAFETY_MAX_DEPTH) {
            if (cursor.isSubtreeCompleted && cursor.id != snapshot.rootId) return true
            cursor = cursor.parentId?.let { snapshot.nodesById[it] }
        }
        return false
    }

    /**
     * 修正当前选中节点：
     * - 若当前选中节点仍存在且未被隐藏，保持不变；
     * - 否则优先选同分支/全树下一个未完成叶子；
     * - 全部完成时保留根节点。
     */
    fun resolveSelectedNodeId(
        snapshot: ChainTreeSnapshot,
        currentSelectedId: Long?,
        hideCompleted: Boolean
    ): Long? {
        if (snapshot.isEmpty) return null
        if (currentSelectedId != null &&
            currentSelectedId in snapshot.nodesById &&
            !isNodeHidden(snapshot, currentSelectedId, hideCompleted)
        ) {
            return currentSelectedId
        }
        return nextIncompleteLeaf(snapshot, currentSelectedId) ?: snapshot.rootId
    }

    /**
     * 顺位推进：优先查找同分支下一个未完成叶子（从当前节点之后的 DFS 顺序起），
     * 找不到再向上逐级回退至全树下一个未完成叶子，全部完成返回 null。
     */
    fun nextIncompleteLeaf(snapshot: ChainTreeSnapshot, fromNodeId: Long?): Long? {
        if (snapshot.isEmpty) return null
        val orderedLeaves = snapshot.orderedIds.mapNotNull { id ->
            snapshot.nodesById[id]?.takeIf { it.isLeaf }
        }
        val incompleteLeaves = orderedLeaves.filter { !it.isCompleted }
        if (incompleteLeaves.isEmpty()) return null
        if (fromNodeId == null || fromNodeId !in snapshot.nodesById) {
            return incompleteLeaves.first().id
        }

        // 先尝试同父节点下的后续兄弟子树
        val fromNode = snapshot.nodesById[fromNodeId]
        val parentId = fromNode?.parentId
        if (parentId != null) {
            val siblings = snapshot.nodesById[parentId]?.childIds.orEmpty()
            val myIdx = siblings.indexOf(fromNodeId)
            if (myIdx >= 0) {
                for (i in (myIdx + 1) until siblings.size) {
                    firstIncompleteLeafInSubtree(snapshot, siblings[i])?.let { return it }
                }
            }
        }

        // 再按全局 DFS 顺序从当前位置往后环绕查找
        val fullOrder = snapshot.orderedIds
        val pos = fullOrder.indexOf(fromNodeId)
        if (pos >= 0) {
            for (offset in 1 until fullOrder.size) {
                val cand = snapshot.nodesById[fullOrder[(pos + offset) % fullOrder.size]] ?: continue
                if (cand.isLeaf && !cand.isCompleted) return cand.id
            }
        }
        return incompleteLeaves.firstOrNull { it.id != fromNodeId }?.id
    }

    private fun firstIncompleteLeafInSubtree(snapshot: ChainTreeSnapshot, startId: Long): Long? {
        val stack = ArrayDeque<Long>()
        val visited = hashSetOf<Long>()
        stack.addLast(startId)
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            if (!visited.add(id)) continue
            val node = snapshot.nodesById[id] ?: continue
            if (node.isLeaf && !node.isCompleted) return node.id
            for (i in node.childIds.lastIndex downTo 0) {
                stack.addLast(node.childIds[i])
            }
        }
        return null
    }

    /** 查找上一节「一句话回想」交接棒：优先当前节点最近一条，无则回退同链最近一条。 */
    fun findHandoffReflection(
        sessions: List<FocusTimerSessionEntity>,
        chainId: Long?,
        nodeId: Long?
    ): String? {
        if (chainId == null) return null
        val withReflection = sessions
            .asSequence()
            .filter {
                it.status == FocusTimerSessionEntity.STATUS_COMPLETED &&
                    it.chainId == chainId &&
                    !it.reflection.isNullOrBlank()
            }
            .sortedByDescending { it.endedAt }
            .toList()
        if (withReflection.isEmpty()) return null
        if (nodeId != null) {
            withReflection.firstOrNull { it.nodeId == nodeId }?.reflection?.trim()?.let { return it }
        }
        return withReflection.firstOrNull()?.reflection?.trim()
    }

    // ===== 左→右自动布局算法 =====

    fun computeLayout(snapshot: ChainTreeSnapshot, hideCompleted: Boolean): MindmapLayout {
        val root = snapshot.root ?: return MindmapLayout()
        val allHiddenExceptRoot = hideCompleted && snapshot.allCompleted

        fun visibleChildrenOf(node: ChainNodeSummary): List<ChainNodeSummary> {
            if (allHiddenExceptRoot) return emptyList()
            return node.childIds.mapNotNull { cid ->
                val child = snapshot.nodesById[cid] ?: return@mapNotNull null
                if (hideCompleted && child.isSubtreeCompleted) null else child
            }
        }

        fun sizeOf(role: ChainNodeRole): Pair<Float, Float> = when (role) {
            ChainNodeRole.ROOT -> ROOT_WIDTH_DP to ROOT_HEIGHT_DP
            ChainNodeRole.BRANCH -> BRANCH_WIDTH_DP to BRANCH_HEIGHT_DP
            ChainNodeRole.LEAF -> LEAF_WIDTH_DP to LEAF_HEIGHT_DP
        }

        val subtreeHeight = hashMapOf<Long, Float>()
        fun measure(node: ChainNodeSummary, depth: Int): Float {
            if (depth > SAFETY_MAX_DEPTH) return LEAF_HEIGHT_DP
            val (_, h) = sizeOf(node.role)
            val vis = visibleChildrenOf(node)
            val total = if (vis.isEmpty()) {
                h
            } else {
                val childrenSum = vis.sumOf { measure(it, depth + 1).toDouble() }.toFloat() +
                    VERTICAL_GAP_DP * (vis.size - 1)
                maxOf(h, childrenSum)
            }
            subtreeHeight[node.id] = total
            return total
        }

        val totalTreeH = measure(root, 1)
        val layouts = mutableListOf<MindmapNodeLayout>()
        val layoutMap = linkedMapOf<Long, MindmapNodeLayout>()
        val edges = mutableListOf<MindmapEdgeLayout>()
        var maxRight = 0f
        var maxBottom = 0f

        fun place(node: ChainNodeSummary, x: Float, topY: Float, depth: Int) {
            if (depth > SAFETY_MAX_DEPTH) return
            val (w, h) = sizeOf(node.role)
            val blockH = subtreeHeight[node.id] ?: h
            val y = topY + (blockH - h) / 2f
            val nl = MindmapNodeLayout(nodeId = node.id, xDp = x, yDp = y, widthDp = w, heightDp = h)
            layouts += nl
            layoutMap[node.id] = nl
            if (nl.rightXDp > maxRight) maxRight = nl.rightXDp
            if (nl.yDp + nl.heightDp > maxBottom) maxBottom = nl.yDp + nl.heightDp

            val vis = visibleChildrenOf(node)
            if (vis.isEmpty()) return
            val childrenSum = vis.sumOf { (subtreeHeight[it.id] ?: LEAF_HEIGHT_DP).toDouble() }.toFloat() +
                VERTICAL_GAP_DP * (vis.size - 1)
            var cursorY = topY + (blockH - childrenSum) / 2f
            val childX = x + w + HORIZONTAL_GAP_DP
            vis.forEach { child ->
                val ch = subtreeHeight[child.id] ?: LEAF_HEIGHT_DP
                place(child, childX, cursorY, depth + 1)
                val childLayout = layoutMap[child.id]
                if (childLayout != null) {
                    edges += MindmapEdgeLayout(
                        fromId = node.id,
                        toId = child.id,
                        startXDp = nl.rightXDp,
                        startYDp = nl.centerYDp,
                        endXDp = childLayout.xDp,
                        endYDp = childLayout.centerYDp,
                        completed = child.isSubtreeCompleted
                    )
                }
                cursorY += ch + VERTICAL_GAP_DP
            }
        }

        place(root, CANVAS_PADDING_DP, CANVAS_PADDING_DP, 1)
        return MindmapLayout(
            nodes = layouts,
            nodesById = layoutMap,
            edges = edges,
            contentWidthDp = maxRight + CANVAS_PADDING_DP,
            contentHeightDp = maxOf(maxBottom, CANVAS_PADDING_DP + totalTreeH) + CANVAS_PADDING_DP,
            allHiddenExceptRoot = allHiddenExceptRoot
        )
    }
}
