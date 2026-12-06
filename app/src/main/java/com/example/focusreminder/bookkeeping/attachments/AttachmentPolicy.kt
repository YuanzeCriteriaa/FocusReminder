package com.example.focusreminder.bookkeeping.attachments

import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
import java.util.UUID

/**
 * 记账附件纯逻辑（v2.9.17）：上限/压缩参数/文件名与 ZIP 条目名映射。
 * 不碰 Android API，便于单测。
 */
object AttachmentPolicy {

    /** 每笔流水最多附件个数。 */
    const val MAX_PER_TRANSACTION = 9

    /** 图片压缩目标：长边像素（JPEG q85），小票/收据文字足够清晰。 */
    const val IMAGE_LONG_EDGE = 1600
    const val IMAGE_JPEG_QUALITY = 85

    /** 备份 ZIP 里附件文件的条目前缀（沿用备份条目名全 ASCII 的口径）。 */
    const val ZIP_ENTRY_PREFIX = "attachments/"
    const val BACKUP_JSON_ENTRY = "focusbook-backup.json"

    fun canAdd(currentCount: Int): Boolean = currentCount < MAX_PER_TRANSACTION

    /** mime → kind；识别不了的类型拒收（返回 null）。 */
    fun kindOf(mime: String?): String? = when {
        mime == null -> null
        mime.startsWith("image/") -> BookTransactionAttachmentEntity.KIND_IMAGE
        mime.startsWith("video/") -> BookTransactionAttachmentEntity.KIND_VIDEO
        else -> null
    }

    fun kindLabel(kind: String): String = when (kind) {
        BookTransactionAttachmentEntity.KIND_VIDEO -> "视频"
        else -> "图片"
    }

    /**
     * BitmapFactory inSampleSize：取 2 的幂，解码后长边不小于目标（再精确缩到目标）。
     * 例：4000px、目标 1600 → sample=2（解码 2000px）。
     */
    fun sampleSizeFor(width: Int, height: Int, targetLongEdge: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= targetLongEdge) {
            sample *= 2
        }
        return sample
    }

    /** 缩略图解码目标长边。 */
    const val THUMB_LONG_EDGE = 512

    /** 大图查看解码目标长边（省内存，不追求原图分辨率）。 */
    const val VIEWER_LONG_EDGE = 2400

    /** 存储文件名：UUID + 按 mime 推断扩展名。 */
    fun fileNameFor(mime: String): String = UUID.randomUUID().toString() + "." + extOf(mime)

    fun extOf(mime: String): String = when (mime) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/3gpp" -> "3gp"
        else -> "bin"
    }

    /** ZIP 里的附件条目名是否合法（attachments/xxx 且不再嵌套目录）。 */
    fun isBackupAttachmentEntry(entryName: String): Boolean =
        entryName.startsWith(ZIP_ENTRY_PREFIX) && !entryName.endsWith("/")

    fun backupEntryNameFor(fileName: String): String = ZIP_ENTRY_PREFIX + fileName

    /** 从 ZIP 条目名取附件文件名；带子目录或为空的视为非法。 */
    fun attachmentFileNameFromEntry(entryName: String): String? =
        entryName.removePrefix(ZIP_ENTRY_PREFIX)
            .takeIf { it.isNotBlank() && !it.contains('/') }
}
