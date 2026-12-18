package com.example.focusreminder.ai

import com.google.gson.JsonParser

/**
 * 混合分段流式协议增量状态机解析器（自然语言正文 + <<<PROPOSALS_JSON>>> 信封）。
 *
 * 特点：
 * 1. 增量消费任意切分粒度的 SSE 文本分片，不会把未闭合的 <<<PROPOS... 泄露到正文展示区；
 * 2. 一旦匹配完整 <<<PROPOSALS_JSON>>>，即刻切入 JSON 缓冲态，正文区冻结不再抖动；
 * 3. 支持可选结束符 <<<END_PROPOSALS_JSON>>> 与 Markdown 代码块包裹；
 * 4. 异常/截断 JSON 自动容错，保留完整自然语言正文不丢内容；
 * 5. 兜底兼容模型忽略分隔符直接返回旧版纯 JSON（含 assistant_note + proposals）的情况。
 */
class AiStreamParser {

    private enum class Phase {
        PROSE,
        PROPOSAL_JSON,
        DONE_PROPOSAL
    }

    private var phase: Phase = Phase.PROSE
    private val proseBuilder = StringBuilder()
    private val holdbackBuffer = StringBuilder()
    private val jsonBuffer = StringBuilder()

    /**
     * 喂入一段新到达的流式文本，返回本次可安全追加到正文 UI 的新增文本片段。
     */
    fun feed(chunk: String): String {
        if (chunk.isEmpty()) return ""
        return when (phase) {
            Phase.PROSE -> feedProse(chunk)
            Phase.PROPOSAL_JSON -> {
                feedProposalJson(chunk)
                ""
            }
            Phase.DONE_PROPOSAL -> ""
        }
    }

    /** 当前已确认可安全展示的正文全量。 */
    fun currentDisplayText(): String = proseBuilder.toString()

    /** 是否已进入提案 JSON 接收阶段（UI 可展示「正在整理操作卡片…」状态）。 */
    fun isReceivingProposals(): Boolean = phase == Phase.PROPOSAL_JSON

    /**
     * 流式结束后调用：冲刷残余 holdback，并解析提案 JSON 信封。
     */
    fun finish(): AiStreamParseResult {
        if (phase == Phase.PROSE && holdbackBuffer.isNotEmpty()) {
            proseBuilder.append(holdbackBuffer)
            holdbackBuffer.setLength(0)
        }

        val proseText = proseBuilder.toString().trimEnd()
        if (phase == Phase.PROSE) {
            // 兜底：若模型完全没写分隔符但返回了合法的纯 JSON 对象（含 assistant_note/proposals）
            val legacyFallback = tryParseLegacyPureJson(proseText)
            if (legacyFallback != null) {
                return legacyFallback
            }
            return AiStreamParseResult(displayText = proseText)
        }

        val rawJson = cleanJsonSection(jsonBuffer.toString())
        if (rawJson.isEmpty()) {
            return AiStreamParseResult(
                displayText = proseText,
                envelope = null,
                rawProposalJson = null,
                parseError = "提案信封为空"
            )
        }

        val envelope = ProposalEnvelopeCodec.decodeEnvelope(rawJson)
        return if (envelope != null) {
            AiStreamParseResult(
                displayText = proseText,
                envelope = envelope,
                rawProposalJson = rawJson,
                parseError = null
            )
        } else {
            AiStreamParseResult(
                displayText = proseText,
                envelope = null,
                rawProposalJson = rawJson,
                parseError = "提案 JSON 解析失败，已保留正文内容"
            )
        }
    }

    private fun feedProse(chunk: String): String {
        holdbackBuffer.append(chunk)
        val combined = holdbackBuffer.toString()
        val delimIndex = combined.indexOf(DELIMITER_START)
        if (delimIndex >= 0) {
            val safeBefore = combined.substring(0, delimIndex)
            val after = combined.substring(delimIndex + DELIMITER_START.length)
            holdbackBuffer.setLength(0)
            proseBuilder.append(safeBefore)
            phase = Phase.PROPOSAL_JSON
            if (after.isNotEmpty()) {
                feedProposalJson(after)
            }
            return safeBefore
        }

        val suffixLen = longestDelimiterPrefixSuffix(combined, DELIMITER_START)
        val safeLen = combined.length - suffixLen
        if (safeLen <= 0) return ""

        val safeEmit = combined.substring(0, safeLen)
        holdbackBuffer.delete(0, safeLen)
        proseBuilder.append(safeEmit)
        return safeEmit
    }

    private fun feedProposalJson(chunk: String) {
        jsonBuffer.append(chunk)
        val endIdx = jsonBuffer.indexOf(DELIMITER_END)
        if (endIdx >= 0) {
            jsonBuffer.setLength(endIdx)
            phase = Phase.DONE_PROPOSAL
        }
    }

    private fun longestDelimiterPrefixSuffix(text: String, delimiter: String): Int {
        val maxCheck = minOf(text.length, delimiter.length - 1)
        for (len in maxCheck downTo 1) {
            if (text.regionMatches(text.length - len, delimiter, 0, len)) {
                return len
            }
        }
        return 0
    }

    private fun cleanJsonSection(raw: String): String {
        var text = raw.trim()
        val endIdx = text.indexOf(DELIMITER_END)
        if (endIdx >= 0) {
            text = text.substring(0, endIdx).trim()
        }
        val fenced = FENCED_JSON_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
        if (!fenced.isNullOrEmpty()) {
            text = fenced
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1).trim()
        }
        return text
    }

    private fun tryParseLegacyPureJson(trimmedText: String): AiStreamParseResult? {
        val text = trimmedText.trim()
        if (!text.startsWith("{") && !text.startsWith("```")) return null
        val cleaned = cleanJsonSection(text)
        if (!cleaned.startsWith("{") || !cleaned.endsWith("}")) return null
        return runCatching {
            val root = JsonParser.parseString(cleaned).asJsonObject
            if (!root.has("proposals") && !root.has("assistant_note") && !root.has("assistantNote")) {
                return null
            }
            val note = root.firstString("assistant_note", "assistantNote", "note", "reply")
                ?.trim()
                .orEmpty()
            val envelope = ProposalEnvelopeCodec.decodeEnvelopeObject(root)
            AiStreamParseResult(
                displayText = note.ifEmpty { if (envelope != null) "已为你整理好以下操作，请核对后确认写入。" else trimmedText },
                envelope = envelope,
                rawProposalJson = if (envelope != null) cleaned else null,
                parseError = null
            )
        }.getOrNull()
    }

    companion object {
        const val DELIMITER_START = "<<<PROPOSALS_JSON>>>"
        const val DELIMITER_END = "<<<END_PROPOSALS_JSON>>>"
        private val FENCED_JSON_REGEX =
            Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    }
}
