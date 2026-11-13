package com.example.focusreminder.notifications

import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.focusreminder.FocusBookApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 读屏捕捉微信「支付成功」页：微信内扫码等不产生通知栏消息的支付也能生成记账草稿。
 * 由 MonitorAccessibilityService 把微信包名的事件转进来。
 *
 * 防误报：要求页面同时存在独立的「支付成功/付款成功」短文本节点和独立的金额节点
 * （聊天消息里的"支付成功"是整段长文本，不会同时满足两个条件）；
 * 同金额 10 分钟内不重复捕捉，叠加草稿层 2 分钟桶去重兜底。
 */
class PaymentScreenDetector(
    private val app: FocusBookApplication,
    private val scope: CoroutineScope
) {
    private var lastScanAt = 0L
    private var lastCapturedAmount: String? = null
    private var lastCapturedAt = 0L

    fun onAccessibilityEvent(event: AccessibilityEvent?, root: AccessibilityNodeInfo?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg != WECHAT_PACKAGE) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastScanAt < SCAN_THROTTLE_MS) return
        lastScanAt = now
        if (root == null) return

        val texts = ArrayList<String>(64)
        collectTexts(root, texts)
        val successNode = texts.firstOrNull {
            it.length <= SUCCESS_NODE_MAX_LEN &&
                (it.contains("支付成功") || it.contains("付款成功"))
        } ?: return
        val amountNode = texts.firstOrNull { text ->
            val amount = extractAmount(text)
            amount != null && (amount.toBigDecimalOrNull()?.signum() ?: 0) > 0
        } ?: return
        val amount = extractAmount(amountNode).orEmpty()

        // 同金额短时间内（如停留在成功页反复触发内容事件）不重复捕捉
        if (amount == lastCapturedAmount && now - lastCapturedAt < RECAPTURE_SUPPRESS_MS) return
        lastCapturedAmount = amount
        lastCapturedAt = now

        scope.launch {
            val draftId = app.container.notificationDraftRepository.matchAndCreateDraft(
                packageName = WECHAT_PACKAGE,
                title = "微信支付（读屏）",
                text = "$successNode ¥$amount",
                postedAt = System.currentTimeMillis()
            ) ?: return@launch
            DraftNotifications.post(app, draftId, "微信支付 ¥$amount（读屏捕捉）")
        }
    }

    /** 从独立金额节点提取纯数字串，如 "¥25.00" → "25.00"；非金额节点返回 null。 */
    private fun extractAmount(text: String): String? {
        val match = AMOUNT_FULL.find(text) ?: return null
        return match.groupValues[1].takeIf { it.isNotEmpty() }
    }

    private fun collectTexts(root: AccessibilityNodeInfo, out: MutableList<String>) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            val childCount = node.childCount
            for (i in 0 until childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
    }

    companion object {
        const val WECHAT_PACKAGE = "com.tencent.mm"
        private const val SCAN_THROTTLE_MS = 500L
        private const val RECAPTURE_SUPPRESS_MS = 10L * 60 * 1000
        private const val SUCCESS_NODE_MAX_LEN = 12
        private const val MAX_NODES = 300

        /** 独立金额节点：整段就是（可选货币符的）数字，如 "¥25.00"、"25.00"。 */
        private val AMOUNT_FULL = Regex("^[¥￥]?\\s*([0-9]+(?:\\.[0-9]{1,2})?)$")
    }
}
