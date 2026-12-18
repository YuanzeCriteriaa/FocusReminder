package com.example.focusreminder.ai

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/**
 * AI 对话图片与本地 OCR 纯策略层（无 Android 依赖，便于 JUnit 单测）。
 */
object AiImagePolicy {
    const val MAX_IMAGES_PER_MESSAGE = 3
    const val STORAGE_LONG_EDGE = 1280
    const val VISION_JPEG_QUALITY = 80
    const val THUMB_LONG_EDGE = 320
    const val VIEWER_LONG_EDGE = 2048
    const val MAX_OCR_TOTAL_CHARS = 6_000

    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type

    fun newFileName(): String = "${UUID.randomUUID()}.jpg"

    /** 计算 2 的幂次降采样率，保证缩放前解码尺寸不致 OOM。 */
    fun sampleSizeFor(width: Int, height: Int, targetLongEdge: Int): Int {
        if (width <= 0 || height <= 0 || targetLongEdge <= 0) return 1
        val longEdge = maxOf(width, height)
        var sample = 1
        while (longEdge / (sample * 2) >= targetLongEdge) {
            sample *= 2
        }
        return sample
    }

    fun encodeFileNamesJson(fileNames: List<String>): String? {
        val cleaned = fileNames.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_IMAGES_PER_MESSAGE)
        if (cleaned.isEmpty()) return null
        return gson.toJson(cleaned)
    }

    fun decodeFileNamesJson(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson<List<String>>(raw, stringListType)
                .orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }

    /** 防提示词注入：转义隔离标签并裁剪超长 OCR 文本。 */
    fun sanitizeOcrText(raw: String, maxChars: Int = MAX_OCR_TOTAL_CHARS): String {
        return raw.trim()
            .take(maxChars)
            .replace("<ocr_text>", "&lt;ocr_text&gt;")
            .replace("</ocr_text>", "&lt;/ocr_text&gt;")
            .replace("<user_data>", "&lt;user_data&gt;")
            .replace("</user_data>", "&lt;/user_data&gt;")
    }

    /** 将多张图片的离线 OCR 结果拼装成安全隔离块。 */
    fun buildOcrPromptBlock(ocrTexts: List<String>): String {
        if (ocrTexts.isEmpty()) return ""
        val perImageLimit = (MAX_OCR_TOTAL_CHARS / ocrTexts.size.coerceAtLeast(1)).coerceAtLeast(800)
        val body = buildString {
            ocrTexts.forEachIndexed { idx, raw ->
                val cleaned = sanitizeOcrText(raw, perImageLimit)
                if (ocrTexts.size > 1) {
                    appendLine("【图 ${idx + 1}】")
                }
                appendLine(cleaned.ifBlank { "（未识别到文字）" })
            }
        }.trim().take(MAX_OCR_TOTAL_CHARS)
        return "<ocr_text>\n$body\n</ocr_text>"
    }
}
