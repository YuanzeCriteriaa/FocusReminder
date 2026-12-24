package com.example.focusreminder.focustimer

import com.example.focusreminder.core.database.FocusChainNodeEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.focustimer.data.ChainNodeRole
import com.example.focusreminder.focustimer.data.FocusChainTreeLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 专注链 5D 导图与叶子清单纯逻辑单元测试（v2.18.0）。 */
class FocusChainTreeLogicTest {

    private fun node(
        id: Long,
        parentId: Long?,
        title: String,
        sortOrder: Int = 0,
        completedAt: Long? = null,
        checklistJson: String? = null
    ) = FocusChainNodeEntity(
        id = id,
        chainId = 1L,
        parentId = parentId,
        title = title,
        sortOrder = sortOrder,
        completedAt = completedAt,
        checklistJson = checklistJson
    )

    private fun session(
        id: Long,
        nodeId: Long?,
        minutes: Long,
        chainId: Long? = 1L,
        status: String = FocusTimerSessionEntity.STATUS_COMPLETED,
        reflection: String? = null,
        endedAt: Long = id * 1000L
    ) = FocusTimerSessionEntity(
        id = id,
        chainId = chainId,
        nodeId = nodeId,
        mode = FocusTimerSessionEntity.MODE_POMODORO,
        status = status,
        actualDurationMillis = minutes * 60_000L,
        startedAt = endedAt - minutes * 60_000L,
        endedAt = endedAt,
        reflection = reflection
    )

    @Test
    fun `清单 JSON 编解码排序与 CRUD 正确`() {
        assertEquals(emptyList<Any>(), FocusChainTreeLogic.parseChecklist(null))
        assertEquals(emptyList<Any>(), FocusChainTreeLogic.parseChecklist("[]"))
        assertNull(FocusChainTreeLogic.encodeChecklist(emptyList()))

        val a = FocusChainTreeLogic.newChecklistItem("做 1-5 题", 0, id = "s1")
        val b = FocusChainTreeLogic.newChecklistItem("对答案", 1, id = "s2")
        val encoded = FocusChainTreeLogic.encodeChecklist(listOf(a, b))
        assertNotNull(encoded)

        val parsed = FocusChainTreeLogic.parseChecklist(encoded)
        assertEquals(2, parsed.size)
        assertEquals("做 1-5 题", parsed[0].text)
        assertFalse(parsed[0].done)

        val toggled = FocusChainTreeLogic.toggleChecklistItem(parsed, "s1")
        assertTrue(toggled[0].done)
        assertFalse(toggled[1].done)

        val renamed = FocusChainTreeLogic.updateChecklistItemText(toggled, "s2", "核对答案并标错")
        assertEquals("核对答案并标错", renamed[1].text)
        // 空白不覆写
        assertEquals("核对答案并标错", FocusChainTreeLogic.updateChecklistItemText(renamed, "s2", "   ")[1].text)

        val removed = FocusChainTreeLogic.removeChecklistItem(renamed, "s1")
        assertEquals(1, removed.size)
        assertEquals("s2", removed[0].id)
        assertEquals(0, removed[0].sortOrder)
    }

    @Test
    fun `树快照汇总-已计时节点再拆子保留原耗时且4层上限准确`() {
        val nodes = listOf(
            node(1L, null, "期末复习"),
            node(2L, 1L, "化学", 0),
            node(3L, 2L, "第一章", 0),
            node(4L, 3L, "刷课后题", 0, completedAt = 100L),
            node(5L, 3L, "整理错题", 1)
        )
        val sessions = listOf(
            // 父节点 2 在拆分前已有 15 分钟耗时
            session(1L, 2L, 15),
            // 叶子 4 耗时 25 分钟
            session(2L, 4L, 25),
            // 放弃记录不计入汇总
            session(3L, 5L, 20, status = FocusTimerSessionEntity.STATUS_ABANDONED)
        )
        val snap = FocusChainTreeLogic.buildTreeSnapshot(nodes, sessions, chainId = 1L)
        assertEquals(1L, snap.rootId)
        assertEquals(40 * 60_000L, snap.totalMillis)
        assertEquals(1, snap.leafDone)
        assertEquals(2, snap.leafTotal)
        assertFalse(snap.allCompleted)
        assertTrue(snap.hasAnyCompleted)

        val n1 = snap.nodesById[1L]!!
        val n2 = snap.nodesById[2L]!!
        val n4 = snap.nodesById[4L]!!
        assertEquals(ChainNodeRole.ROOT, n1.role)
        assertEquals(ChainNodeRole.BRANCH, n2.role)
        assertEquals(ChainNodeRole.LEAF, n4.role)
        assertEquals(15 * 60_000L, n2.ownMillis)
        assertEquals(40 * 60_000L, n2.totalMillis)
        assertTrue(n2.hasRetainedDataOnSplit)

        // 4 层上限校验（含根）：深度 1..3 允许建子，深度 4 拦截
        assertTrue(FocusChainTreeLogic.canAddChildTo(snap, 1L))
        assertTrue(FocusChainTreeLogic.canAddChildTo(snap, 3L))
        assertFalse(FocusChainTreeLogic.canAddChildTo(snap, 4L))
        assertFalse(FocusChainTreeLogic.canAddSiblingOf(snap, 1L))
        assertTrue(FocusChainTreeLogic.canAddSiblingOf(snap, 4L))
    }

    @Test
    fun `整支隐藏已完成-全员完成保留根节点并自动修正选中节点`() {
        val nodes = listOf(
            node(1L, null, "根"),
            node(2L, 1L, "分支A", 0),
            node(3L, 2L, "A1", 0, completedAt = 10L),
            node(4L, 1L, "分支B", 1),
            node(5L, 4L, "B1", 0),
            node(6L, 4L, "B2", 1)
        )
        val snap = FocusChainTreeLogic.buildTreeSnapshot(nodes, emptyList())
        assertTrue(snap.nodesById[2L]!!.isSubtreeCompleted)
        assertFalse(snap.nodesById[4L]!!.isSubtreeCompleted)

        // 开启隐藏：分支A 整支隐藏，进度仍保留全量 1/3
        val layout = FocusChainTreeLogic.computeLayout(snap, hideCompleted = true)
        assertFalse(layout.allHiddenExceptRoot)
        assertFalse(2L in layout.nodesById)
        assertFalse(3L in layout.nodesById)
        assertTrue(4L in layout.nodesById)
        assertEquals(1, snap.leafDone)
        assertEquals(3, snap.leafTotal)

        // 选中已隐藏的 A1 -> 自动切到下一个未完成叶子 B1
        assertEquals(5L, FocusChainTreeLogic.resolveSelectedNodeId(snap, 3L, hideCompleted = true))
        // 顺位推进：从 B1 -> B2
        assertEquals(6L, FocusChainTreeLogic.nextIncompleteLeaf(snap, 5L))

        // 全员完成 -> 保留根节点并标 allHiddenExceptRoot = true
        val allDoneNodes = nodes.map { if (it.id in setOf(3L, 5L, 6L)) it.copy(completedAt = 20L) else it }
        val doneSnap = FocusChainTreeLogic.buildTreeSnapshot(allDoneNodes, emptyList())
        assertTrue(doneSnap.allCompleted)
        val doneLayout = FocusChainTreeLogic.computeLayout(doneSnap, hideCompleted = true)
        assertTrue(doneLayout.allHiddenExceptRoot)
        assertEquals(listOf(1L), doneLayout.nodes.map { it.nodeId })
        assertEquals(1L, FocusChainTreeLogic.resolveSelectedNodeId(doneSnap, 6L, hideCompleted = true))
    }

    @Test
    fun `防环保护与交接棒回想优先当前节点回退同链`() {
        val cyclic = listOf(
            node(1L, null, "根"),
            node(2L, 3L, "A"),
            node(3L, 2L, "B")
        )
        val snap = FocusChainTreeLogic.buildTreeSnapshot(cyclic, emptyList())
        assertEquals(1L, snap.rootId)
        val subIds = FocusChainTreeLogic.collectSubtreeIds(cyclic, 2L)
        assertEquals(setOf(2L, 3L), subIds.toSet())

        val sessions = listOf(
            session(1L, 10L, 20, reflection = "同链最新", endedAt = 5000L),
            session(2L, 20L, 20, reflection = "节点20旧回想", endedAt = 3000L),
            session(3L, 20L, 20, reflection = "   ", endedAt = 6000L)
        )
        assertEquals("节点20旧回想", FocusChainTreeLogic.findHandoffReflection(sessions, 1L, 20L))
        assertEquals("同链最新", FocusChainTreeLogic.findHandoffReflection(sessions, 1L, 99L))
        assertNull(FocusChainTreeLogic.findHandoffReflection(sessions, 2L, 20L))
    }
}
