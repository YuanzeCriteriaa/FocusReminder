package com.example.focusreminder.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMarkdownParserTest {

    @Test
    fun `解析混合段落、无序列表、有序列表与标题`() {
        val md = """
            你好！我是你的时账助手。

            ### 最近 7 天情况
            - **记账**：26 笔，支出 **477.88 元**，收入 0。
            - **日程**：9 条；其中 **12-23 14:30 寒假母校行培训会** 还没到。
            1. 第一步看账单
            2. 第二步核对预算

            > 省钱就吃 H5

            ---
            直接说就行。
        """.trimIndent()

        val blocks = AiMarkdownParser.parseBlocks(md)
        assertEquals(9, blocks.size)
        assertEquals(MdBlock.Paragraph("你好！我是你的时账助手。"), blocks[0])
        assertEquals(MdBlock.Heading(3, "最近 7 天情况"), blocks[1])
        assertTrue(blocks[2] is MdBlock.BulletItem)
        assertEquals("**记账**：26 笔，支出 **477.88 元**，收入 0。", (blocks[2] as MdBlock.BulletItem).text)
        assertTrue(blocks[3] is MdBlock.BulletItem)
        assertEquals(MdBlock.OrderedItem("1", "第一步看账单"), blocks[4])
        assertEquals(MdBlock.OrderedItem("2", "第二步核对预算"), blocks[5])
        assertEquals(MdBlock.Blockquote("省钱就吃 H5"), blocks[6])
        assertEquals(MdBlock.Divider, blocks[7])
        assertEquals(MdBlock.Paragraph("直接说就行。"), blocks[8])
    }

    @Test
    fun `解析包含分隔线和尾段`() {
        val md = """
            前文
            ---
            后文
        """.trimIndent()

        val blocks = AiMarkdownParser.parseBlocks(md)
        assertEquals(
            listOf(
                MdBlock.Paragraph("前文"),
                MdBlock.Divider,
                MdBlock.Paragraph("后文")
            ),
            blocks
        )
    }

    @Test
    fun `解析行内粗体、斜体、代码与删除线，不误伤算术乘号`() {
        val inlines = AiMarkdownParser.parseInlines(
            "**记账**：2 * 3 = 6，使用 `H5` 吃 *午饭*，~~原价 30~~"
        )
        assertEquals(
            listOf(
                MdInline.Bold("记账"),
                MdInline.Plain("：2 * 3 = 6，使用 "),
                MdInline.Code("H5"),
                MdInline.Plain(" 吃 "),
                MdInline.Italic("午饭"),
                MdInline.Plain("，"),
                MdInline.Strike("原价 30")
            ),
            inlines
        )
    }

    @Test
    fun `流式阶段末尾未闭合粗体平滑隐藏裸星号`() {
        val streaming = AiMarkdownParser.parseInlines("支出 **477.8", isStreaming = true)
        assertEquals(
            listOf(
                MdInline.Plain("支出 "),
                MdInline.Bold("477.8")
            ),
            streaming
        )

        val finished = AiMarkdownParser.parseInlines("支出 **477.8", isStreaming = false)
        assertEquals(listOf(MdInline.Plain("支出 **477.8")), finished)
    }

    @Test
    fun `流式未闭合代码块安全解析不崩溃`() {
        val md = """
            示例：
            ```kotlin
            val a = 1
        """.trimIndent()
        val blocks = AiMarkdownParser.parseBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(MdBlock.CodeBlock("kotlin", "val a = 1"), blocks[1])
    }
}
