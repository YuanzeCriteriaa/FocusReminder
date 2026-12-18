package com.example.focusreminder.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 轻量零依赖 Markdown 块级 AST，供全屏 AI 对话页渲染自然语言正文。
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MdBlock
    data class OrderedItem(val number: String, val text: String, val indentLevel: Int = 0) : MdBlock
    data class Blockquote(val text: String) : MdBlock
    data class CodeBlock(val language: String?, val code: String) : MdBlock
    data object Divider : MdBlock
}

sealed interface MdInline {
    data class Plain(val text: String) : MdInline
    data class Bold(val text: String) : MdInline
    data class Italic(val text: String) : MdInline
    data class BoldItalic(val text: String) : MdInline
    data class Code(val text: String) : MdInline
    data class Strike(val text: String) : MdInline
}

object AiMarkdownParser {

    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+)$")
    private val BULLET_REGEX = Regex("^(\\s*)[-*•+]\\s+(.+)$")
    private val ORDERED_REGEX = Regex("^(\\s*)(\\d+)[.)]\\s+(.+)$")
    private val DIVIDER_REGEX = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parseBlocks(markdown: String): List<MdBlock> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MdBlock>()
        val paragraphLines = mutableListOf<String>()
        val quoteLines = mutableListOf<String>()

        var inCodeBlock = false
        var codeLang: String? = null
        val codeLines = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphLines.isNotEmpty()) {
                blocks += MdBlock.Paragraph(paragraphLines.joinToString("\n"))
                paragraphLines.clear()
            }
        }

        fun flushQuote() {
            if (quoteLines.isNotEmpty()) {
                blocks += MdBlock.Blockquote(quoteLines.joinToString("\n"))
                quoteLines.clear()
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()

            if (inCodeBlock) {
                if (trimmed.startsWith("```")) {
                    blocks += MdBlock.CodeBlock(codeLang, codeLines.joinToString("\n"))
                    codeLines.clear()
                    codeLang = null
                    inCodeBlock = false
                } else {
                    codeLines += rawLine
                }
                continue
            }

            if (trimmed.startsWith("```")) {
                flushParagraph()
                flushQuote()
                inCodeBlock = true
                codeLang = trimmed.removePrefix("```").trim().ifEmpty { null }
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                flushQuote()
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                quoteLines += trimmed.removePrefix(">").trimStart()
                continue
            } else {
                flushQuote()
            }

            if (DIVIDER_REGEX.matches(rawLine)) {
                flushParagraph()
                blocks += MdBlock.Divider
                continue
            }

            HEADING_REGEX.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks += MdBlock.Heading(
                    level = m.groupValues[1].length.coerceIn(1, 6),
                    text = m.groupValues[2].trim()
                )
                continue
            }

            BULLET_REGEX.matchEntire(rawLine)?.let { m ->
                flushParagraph()
                val indent = (m.groupValues[1].length / 2).coerceIn(0, 3)
                blocks += MdBlock.BulletItem(
                    text = m.groupValues[2].trim(),
                    indentLevel = indent
                )
                continue
            }

            ORDERED_REGEX.matchEntire(rawLine)?.let { m ->
                flushParagraph()
                val indent = (m.groupValues[1].length / 2).coerceIn(0, 3)
                blocks += MdBlock.OrderedItem(
                    number = m.groupValues[2],
                    text = m.groupValues[3].trim(),
                    indentLevel = indent
                )
                continue
            }

            paragraphLines += trimmed
        }

        if (inCodeBlock) {
            blocks += MdBlock.CodeBlock(codeLang, codeLines.joinToString("\n"))
        }
        flushParagraph()
        flushQuote()
        return blocks
    }

    /**
     * 行内语法解析：**粗体**、*斜体*、***粗斜体***、`行内代码`、~~删除线~~。
     * 流式生成中若末尾出现尚未闭合的 `**`，传 [isStreaming]=true 可平滑隐藏裸星号防闪烁。
     */
    fun parseInlines(text: String, isStreaming: Boolean = false): List<MdInline> {
        if (text.isEmpty()) return emptyList()
        val result = mutableListOf<MdInline>()
        val plainBuf = StringBuilder()
        var i = 0
        val n = text.length

        fun flushPlain() {
            if (plainBuf.isNotEmpty()) {
                result += MdInline.Plain(plainBuf.toString())
                plainBuf.setLength(0)
            }
        }

        while (i < n) {
            // 1. 行内代码 `...`
            if (text[i] == '`') {
                val close = text.indexOf('`', i + 1)
                if (close > i + 1) {
                    flushPlain()
                    result += MdInline.Code(text.substring(i + 1, close))
                    i = close + 1
                    continue
                }
            }

            // 2. 粗斜体 ***...***
            if (text.startsWith("***", i)) {
                val close = text.indexOf("***", i + 3)
                if (close > i + 3) {
                    flushPlain()
                    result += MdInline.BoldItalic(text.substring(i + 3, close))
                    i = close + 3
                    continue
                }
            }

            // 3. 粗体 **...** 或 __...__
            if (text.startsWith("**", i) || text.startsWith("__", i)) {
                val marker = text.substring(i, i + 2)
                val close = text.indexOf(marker, i + 2)
                if (close > i + 2) {
                    flushPlain()
                    result += MdInline.Bold(text.substring(i + 2, close))
                    i = close + 2
                    continue
                } else if (isStreaming && marker == "**") {
                    // 流式尚未闭合的尾部粗体：直接按粗体平滑显示，不暴露原始 **
                    val rest = text.substring(i + 2)
                    flushPlain()
                    if (rest.isNotEmpty()) {
                        result += MdInline.Bold(rest)
                    }
                    break
                }
            }

            // 4. 删除线 ~~...~~
            if (text.startsWith("~~", i)) {
                val close = text.indexOf("~~", i + 2)
                if (close > i + 2) {
                    flushPlain()
                    result += MdInline.Strike(text.substring(i + 2, close))
                    i = close + 2
                    continue
                }
            }

            // 5. 斜体 *...*（避免误伤空白两侧的乘号，如 `2 * 3`）
            if (text[i] == '*' && i + 1 < n && !text[i + 1].isWhitespace()) {
                val close = text.indexOf('*', i + 1)
                if (close > i + 1 && !text[close - 1].isWhitespace()) {
                    flushPlain()
                    result += MdInline.Italic(text.substring(i + 1, close))
                    i = close + 1
                    continue
                }
            }

            plainBuf.append(text[i])
            i++
        }

        flushPlain()
        return result
    }
}

/**
 * 面向中文移动端阅读优化的 AI 正文排版渲染器：
 * - 正文 15sp / 行高 24sp（1.6x）/ 字距 0.15sp，消除 M3 bodyLarge 默认 0.5sp 过宽字距；
 * - 列表采用悬挂缩进，换行对齐文字首列；
 * - 粗体自动提升字重与对比度，关键金额与日期一眼可扫；
 * - 支持长按自由划词复制。
 */
@Composable
fun AiMarkdownText(
    markdown: String,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { AiMarkdownParser.parseBlocks(markdown) }
    val bodyColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    val boldColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val inlineCodeFg = MaterialTheme.colorScheme.onSurface

    val baseBodyStyle = remember(bodyColor) {
        TextStyle(
            fontSize = 15.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.15.sp,
            color = bodyColor
        )
    }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            blocks.forEachIndexed { index, block ->
                val isLastBlock = index == blocks.lastIndex
                val streamThisBlock = isStreaming && isLastBlock

                if (index > 0) {
                    val prev = blocks[index - 1]
                    val gap = when {
                        isListItem(prev) && isListItem(block) -> 6.dp
                        block is MdBlock.Heading -> 14.dp
                        else -> 10.dp
                    }
                    Spacer(Modifier.height(gap))
                }

                when (block) {
                    is MdBlock.Heading -> {
                        val (fontSize, lineHeight, weight) = when (block.level) {
                            1 -> Triple(18.sp, 26.sp, FontWeight.Bold)
                            2 -> Triple(16.5.sp, 24.sp, FontWeight.SemiBold)
                            else -> Triple(15.5.sp, 23.sp, FontWeight.SemiBold)
                        }
                        Text(
                            text = buildInlineAnnotatedString(
                                text = block.text,
                                isStreaming = streamThisBlock,
                                boldColor = boldColor,
                                codeBg = inlineCodeBg,
                                codeFg = inlineCodeFg
                            ),
                            style = TextStyle(
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                fontWeight = weight,
                                letterSpacing = 0.1.sp,
                                color = boldColor
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineAnnotatedString(
                                text = block.text,
                                isStreaming = streamThisBlock,
                                boldColor = boldColor,
                                codeBg = inlineCodeBg,
                                codeFg = inlineCodeFg
                            ),
                            style = baseBodyStyle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is MdBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // 与 24.sp 首行基线居中的圆点标记
                            Box(
                                modifier = Modifier
                                    .padding(top = 9.5.dp, start = 2.dp, end = 10.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(mutedColor.copy(alpha = 0.75f))
                            )
                            Text(
                                text = buildInlineAnnotatedString(
                                    text = block.text,
                                    isStreaming = streamThisBlock,
                                    boldColor = boldColor,
                                    codeBg = inlineCodeBg,
                                    codeFg = inlineCodeFg
                                ),
                                style = baseBodyStyle,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.OrderedItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${block.number}.",
                                style = baseBodyStyle.copy(
                                    color = mutedColor,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier
                                    .widthIn(min = 22.dp)
                                    .padding(end = 6.dp)
                            )
                            Text(
                                text = buildInlineAnnotatedString(
                                    text = block.text,
                                    isStreaming = streamThisBlock,
                                    boldColor = boldColor,
                                    codeBg = inlineCodeBg,
                                    codeFg = inlineCodeFg
                                ),
                                style = baseBodyStyle,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.Blockquote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = buildInlineAnnotatedString(
                                    text = block.text,
                                    isStreaming = streamThisBlock,
                                    boldColor = boldColor,
                                    codeBg = inlineCodeBg,
                                    codeFg = inlineCodeFg
                                ),
                                style = baseBodyStyle.copy(color = mutedColor),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.CodeBlock -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!block.language.isNullOrBlank()) {
                                    Text(
                                        text = block.language,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mutedColor
                                    )
                                }
                                Text(
                                    text = block.code,
                                    style = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = boldColor
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }

                    MdBlock.Divider -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun isListItem(block: MdBlock): Boolean =
    block is MdBlock.BulletItem || block is MdBlock.OrderedItem

private fun buildInlineAnnotatedString(
    text: String,
    isStreaming: Boolean,
    boldColor: Color,
    codeBg: Color,
    codeFg: Color
): AnnotatedString {
    val tokens = AiMarkdownParser.parseInlines(text, isStreaming = isStreaming)
    return buildAnnotatedString {
        tokens.forEach { token ->
            when (token) {
                is MdInline.Plain -> append(token.text)
                is MdInline.Bold -> withStyle(
                    SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)
                ) { append(token.text) }
                is MdInline.Italic -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic)
                ) { append(token.text) }
                is MdInline.BoldItalic -> withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        color = boldColor
                    )
                ) { append(token.text) }
                is MdInline.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.5.sp,
                        background = codeBg,
                        color = codeFg
                    )
                ) { append(" ${token.text} ") }
                is MdInline.Strike -> withStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough)
                ) { append(token.text) }
            }
        }
    }
}
