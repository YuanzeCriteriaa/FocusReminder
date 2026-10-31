package com.example.focusreminder.bookkeeping.importing

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

object TextDecoder {

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = Charset.forName("UTF-8")
        try {
            return utf8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            // 继续尝试 GB18030（兼容 GBK/GB2312）
        }
        return runCatching { String(bytes, Charset.forName("GB18030")) }
            .getOrElse { String(bytes, Charsets.UTF_8) }
    }
}

object CsvParser {

    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var index = 0

        fun finishRow() {
            row.add(field.toString())
            field.clear()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }

        while (index < text.length) {
            val char = text[index]
            if (inQuotes) {
                when {
                    char == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                        field.append('"')
                        index++
                    }

                    char == '"' -> inQuotes = false
                    else -> field.append(char)
                }
            } else {
                when (char) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.clear()
                    }

                    '\r' -> {
                        if (index + 1 >= text.length || text[index + 1] != '\n') finishRow()
                    }

                    '\n' -> finishRow()
                    else -> field.append(char)
                }
            }
            index++
        }

        if (field.isNotEmpty() || row.isNotEmpty()) finishRow()
        return rows
    }
}

/**
 * 极简 XLSX 读取器：只读取第一个工作表的单元格文本。
 * 微信/支付宝导出的表格是简单二维表，不需要完整实现样式与公式。
 */
object XlsxParser {

    private const val MAX_XML_BYTES = 25 * 1024 * 1024

    fun read(bytes: ByteArray): List<List<String>> {
        val wanted = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!entry.isDirectory &&
                    (name == "xl/sharedStrings.xml" ||
                        (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")))
                ) {
                    wanted[name] = zip.readEntryBytes()
                }
                entry = zip.nextEntry
            }
        }

        val sharedStrings = wanted["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val sheetName = wanted.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .minOrNull()
            ?: throw ImportFormatException("XLSX 中未找到工作表")

        return parseSheet(wanted.getValue(sheetName), sharedStrings)
    }

    private fun ZipInputStream.readEntryBytes(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > MAX_XML_BYTES) {
                throw ImportFormatException("XLSX 内容过大，无法导入")
            }
        }
        return output.toByteArray()
    }

    private fun newDocument(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching {
            factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
            )
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val document = newDocument(bytes)
        val items = document.getElementsByTagName("si")
        for (index in 0 until items.length) {
            val item = items.item(index) as Element
            val texts = item.getElementsByTagName("t")
            val builder = StringBuilder()
            for (textIndex in 0 until texts.length) {
                builder.append(texts.item(textIndex).textContent)
            }
            result.add(builder.toString())
        }
        return result
    }

    private fun parseSheet(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableMapOf<Int, MutableMap<Int, String>>()
        val document = newDocument(bytes)
        val rowNodes = document.getElementsByTagName("row")
        for (rowIndex in 0 until rowNodes.length) {
            val rowElement = rowNodes.item(rowIndex) as Element
            val rowNumber = rowElement.getAttribute("r").toIntOrNull()?.minus(1) ?: rowIndex
            val cells = rowElement.getElementsByTagName("c")
            for (cellIndex in 0 until cells.length) {
                val cell = cells.item(cellIndex) as Element
                val column = columnFromReference(cell.getAttribute("r"))
                if (column < 0) continue
                val type = cell.getAttribute("t")
                val valueElement = cell.getElementsByTagName("v").item(0)
                val rawValue = valueElement?.textContent ?: ""
                val value = when (type) {
                    "s" -> rawValue.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                    "inlineStr" -> {
                        val inline = cell.getElementsByTagName("t").item(0)
                        inline?.textContent ?: ""
                    }

                    else -> rawValue
                }
                if (value.isNotEmpty()) {
                    rows.getOrPut(rowNumber) { mutableMapOf() }[column] = value
                }
            }
        }

        if (rows.isEmpty()) return emptyList()
        val maxRow = rows.keys.max()
        val maxColumn = rows.values.flatMap { it.keys }.maxOrNull() ?: return emptyList()
        return (0..maxRow).map { row ->
            val cells = rows[row] ?: return@map emptyList()
            (0..maxColumn).map { column -> cells[column] ?: "" }
        }
    }

    private fun columnFromReference(reference: String?): Int {
        if (reference.isNullOrBlank()) return -1
        var column = 0
        for (char in reference) {
            if (char.isLetter()) {
                column = column * 26 + (char.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return column - 1
    }
}
