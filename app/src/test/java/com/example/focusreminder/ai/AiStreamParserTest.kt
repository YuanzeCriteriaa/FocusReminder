package com.example.focusreminder.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiStreamParserTest {

    @Test
    fun `逐字符切分分隔符不会向正文泄露任何前缀`() {
        val full = buildString {
            append("帮你记好了这笔午餐，顺手安排明早开会。")
            append("\n")
            append(AiStreamParser.DELIMITER_START)
            append("\n")
            append(
                """
                {
                  "version": 1,
                  "card_title": "待确认 2 项",
                  "proposals": [
                    {
                      "id": "p1",
                      "type": "ledger",
                      "action": "create",
                      "title": "二食堂午饭",
                      "subtitle": "支出 ¥18.50 · 餐饮",
                      "payload": {"txType": "EXPENSE", "amount": 18.5, "categoryName": "餐饮"}
                    },
                    {
                      "id": "p2",
                      "type": "schedule",
                      "action": "create",
                      "title": "组会",
                      "payload": {"startAt": 1766019600000, "endAt": 1766023200000}
                    }
                  ]
                }
                """.trimIndent()
            )
            append("\n")
            append(AiStreamParser.DELIMITER_END)
        }

        val parser = AiStreamParser()
        val streamedProse = StringBuilder()
        for (ch in full) {
            val delta = parser.feed(ch.toString())
            streamedProse.append(delta)
            assertFalse(
                "正文流式输出不应包含分隔符片段: $streamedProse",
                streamedProse.toString().contains("<<<")
            )
        }

        val result = parser.finish()
        assertEquals("帮你记好了这笔午餐，顺手安排明早开会。", result.displayText)
        assertNull(result.parseError)
        assertNotNull(result.envelope)
        assertEquals("待确认 2 项", result.envelope!!.cardTitle)
        assertEquals(2, result.envelope!!.proposals.size)
        assertEquals("ledger", result.envelope!!.proposals[0].type)
        assertEquals(18.5, result.envelope!!.proposals[0].payloadDouble("amount")!!, 0.001)
        assertEquals("schedule", result.envelope!!.proposals[1].type)
    }

    @Test
    fun `正文中出现普通尖括号前缀能正确冲刷不丢字`() {
        val parser = AiStreamParser()
        val emitted = StringBuilder()
        emitted.append(parser.feed("数学不等式：x << "))
        emitted.append(parser.feed("y，另外 <<<不是分隔符>>> 照常显示。"))
        val result = parser.finish()
        assertEquals("数学不等式：x << y，另外 <<<不是分隔符>>> 照常显示。", result.displayText)
        assertNull(result.envelope)
        assertNull(result.parseError)
    }

    @Test
    fun `支持未知类型保留与代码块包裹 JSON`() {
        val raw = """
            已为你整理新模块提案：
            ${AiStreamParser.DELIMITER_START}
            ```json
            {
              "version": 1,
              "proposals": [
                {
                  "id": "u1",
                  "type": "future_habit_tracker",
                  "title": "每天喝水 8 杯",
                  "payload": {"target": 8}
                }
              ]
            }
            ```
        """.trimIndent()

        val parser = AiStreamParser()
        parser.feed(raw)
        assertTrue(parser.isReceivingProposals())
        val result = parser.finish()

        assertEquals("已为你整理新模块提案：", result.displayText)
        assertNull(result.parseError)
        assertNotNull(result.envelope)
        assertEquals(1, result.envelope!!.proposals.size)
        val item = result.envelope!!.proposals[0]
        assertEquals("future_habit_tracker", item.type)
        assertEquals(8, item.payloadInt("target"))
    }

    @Test
    fun `截断或畸形 JSON 时完整保留自然语言正文并标记错误`() {
        val raw = """
            我帮你整理了下午安排，但网络中途断开。
            ${AiStreamParser.DELIMITER_START}
            {"version": 1, "proposals": [{"id": "p1", "type": "todo"
        """.trimIndent()

        val parser = AiStreamParser()
        parser.feed(raw)
        val result = parser.finish()

        assertEquals("我帮你整理了下午安排，但网络中途断开。", result.displayText)
        assertNull(result.envelope)
        assertNotNull(result.parseError)
    }

    @Test
    fun `兼容旧版纯 JSON 响应兜底解析`() {
        val raw = """
            {
              "assistant_note": "已识别到一笔支出",
              "proposals": [
                {
                  "type": "ledger",
                  "title": "咖啡",
                  "amount": 15.0
                }
              ]
            }
        """.trimIndent()

        val parser = AiStreamParser()
        parser.feed(raw)
        val result = parser.finish()

        assertEquals("已识别到一笔支出", result.displayText)
        assertNotNull(result.envelope)
        assertEquals(1, result.envelope!!.proposals.size)
        assertEquals(15.0, result.envelope!!.proposals[0].payloadDouble("amount")!!, 0.001)
    }

    @Test
    fun `SSE delta 提取正确解析文本分片`() {
        val client = OpenAiCompatibleClient()
        val deltaJson = """{"choices":[{"delta":{"content":"你好，"}}]}"""
        assertEquals("你好，", client.extractStreamDelta(deltaJson))
        assertNull(client.extractStreamDelta("""{"choices":[{"delta":{}}]}"""))
    }
}
