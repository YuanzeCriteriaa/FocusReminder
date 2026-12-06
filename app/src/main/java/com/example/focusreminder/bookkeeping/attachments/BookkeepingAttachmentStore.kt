package com.example.focusreminder.bookkeeping.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.focusreminder.core.database.BookTransactionAttachmentDao
import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 记账附件文件仓（v2.9.17）：filesDir/attachments/ 是 App 首个持久文件区。
 * 图片统一压成长边 1600px 的 JPEG（EXIF 旋转烤进像素）；视频原样拷贝。
 * 文件名 UUID 生成，与来源文件解耦，删除来源不影响附件。
 */
class BookkeepingAttachmentStore(
    private val context: Context,
    private val dao: BookTransactionAttachmentDao
) {

    data class StagedAttachment(
        val file: File,
        val kind: String,
        val mime: String,
        val sizeBytes: Long
    )

    val attachmentsDir: File
        get() = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun fileFor(fileName: String): File = File(attachmentsDir, fileName)

    /** TakePicture 需要预先给出目标文件，拍照完成后 stageCameraFile 再压缩。 */
    fun newCameraFile(): File = File(attachmentsDir, AttachmentPolicy.fileNameFor("image/jpeg"))

    fun contentUriFor(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** 相册图片 → 压缩拷贝进附件目录。失败返回 null（调用方无需清理）。 */
    suspend fun stageImageFromUri(uri: Uri): StagedAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInput(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val decoded = openInput(uri)?.use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().apply {
                        inSampleSize = AttachmentPolicy.sampleSizeFor(
                            bounds.outWidth,
                            bounds.outHeight,
                            AttachmentPolicy.IMAGE_LONG_EDGE
                        )
                    }
                )
            } ?: return@runCatching null
            val oriented = exifRotateFromUri(uri, decoded)
            val scaled = scaleToLongEdge(oriented, AttachmentPolicy.IMAGE_LONG_EDGE)
            encodeToJpeg(scaled, "image/jpeg")
        }.getOrNull()
    }

    /** 拍好的照片 → EXIF 矫正后压缩，就地重写该文件。 */
    suspend fun stageCameraFile(file: File): StagedAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = AttachmentPolicy.sampleSizeFor(
                        bounds.outWidth,
                        bounds.outHeight,
                        AttachmentPolicy.IMAGE_LONG_EDGE
                    )
                }
            ) ?: return@runCatching null
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val oriented = rotateByExif(decoded, orientation)
            val scaled = scaleToLongEdge(oriented, AttachmentPolicy.IMAGE_LONG_EDGE)
            encodeToJpeg(scaled, "image/jpeg", targetFile = file)
        }.getOrNull()
    }

    /** 相册视频 → 原样拷贝进附件目录。 */
    suspend fun stageVideoFromUri(uri: Uri): StagedAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri) ?: "video/mp4"
            if (AttachmentPolicy.kindOf(mime) != BookTransactionAttachmentEntity.KIND_VIDEO) {
                return@runCatching null
            }
            val outFile = fileFor(AttachmentPolicy.fileNameFor(mime))
            openInput(uri)?.use { input ->
                FileOutputStream(outFile).use { input.copyTo(it) }
            } ?: return@runCatching null
            if (outFile.length() <= 0L) {
                outFile.delete()
                return@runCatching null
            }
            StagedAttachment(
                file = outFile,
                kind = BookTransactionAttachmentEntity.KIND_VIDEO,
                mime = mime,
                sizeBytes = outFile.length()
            )
        }.getOrNull()
    }

    /** 附件落库（保存流水成功后调用）。 */
    suspend fun insertForTransaction(transactionId: Long, staged: List<StagedAttachment>) {
        if (staged.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.insertAll(
            staged.mapIndexed { index, item ->
                BookTransactionAttachmentEntity(
                    transactionId = transactionId,
                    fileName = item.file.name,
                    kind = item.kind,
                    mime = item.mime,
                    sizeBytes = item.sizeBytes,
                    displayOrder = index,
                    createdAt = now
                )
            }
        )
    }

    /** 删流水时清附件：先删文件再删行（行删了就查不到文件名了）。 */
    suspend fun deleteForTransactions(transactionIds: List<Long>) {
        if (transactionIds.isEmpty()) return
        val rows = dao.listByTransactions(transactionIds)
        dao.deleteForTransactions(transactionIds)
        rows.forEach { runCatching { fileFor(it.fileName).delete() } }
    }

    suspend fun deleteByIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        val rows = dao.listByIds(ids)
        dao.deleteByIds(ids)
        rows.forEach { runCatching { fileFor(it.fileName).delete() } }
    }

    /** 仅 JSON 恢复后对账：文件不在的行清掉，返回清理行数。 */
    suspend fun pruneMissingFiles(): Int {
        val rows = dao.listAll()
        val missing = rows.filter { !fileFor(it.fileName).isFile }
        if (missing.isNotEmpty()) dao.deleteByIds(missing.map { it.id })
        return missing.size
    }

    /** 恢复后对账：删掉没有任何行引用的孤儿文件，返回清理个数。 */
    suspend fun sweepOrphanFiles(): Int {
        val names = dao.listAll().map { it.fileName }.toSet()
        var swept = 0
        attachmentsDir.listFiles()?.forEach { file ->
            if (file.name !in names && file.delete()) swept++
        }
        return swept
    }

    /** ZIP 恢复前清空附件目录（随后换入备份里的文件）。 */
    fun wipeFiles() {
        attachmentsDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** 缩略图/查看图解码（阻塞，须在 IO 线程调）。视频取首帧。 */
    fun decodeBitmap(file: File, kind: String, targetLongEdge: Int): Bitmap? {
        return runCatching {
            if (kind == BookTransactionAttachmentEntity.KIND_VIDEO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.getFrameAtTime(0L)
                } finally {
                    retriever.release()
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val orientation = runCatching {
                    ExifInterface(file.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                val decoded = BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply {
                        inSampleSize = AttachmentPolicy.sampleSizeFor(
                            bounds.outWidth,
                            bounds.outHeight,
                            targetLongEdge
                        )
                    }
                ) ?: return@runCatching null
                scaleToLongEdge(rotateByExif(decoded, orientation), targetLongEdge)
            }
        }.getOrNull()
    }

    /** 备份用：附件文件行 + 磁盘文件（稳定排序，保证 ZIP 条目顺序可复现）。 */
    suspend fun backupRows(): List<BookTransactionAttachmentEntity> = dao.loadAllBackup()

    fun backupFiles(): List<File> =
        attachmentsDir.listFiles()?.sortedBy { it.name }.orEmpty()

    private fun openInput(uri: Uri): InputStream? = context.contentResolver.openInputStream(uri)

    /** 写入 attachments/ 下新文件（targetFile 给定时就地重写）。 */
    private fun encodeToJpeg(
        bitmap: Bitmap,
        mime: String,
        targetFile: File? = null
    ): StagedAttachment? {
        val outFile = targetFile ?: fileFor(AttachmentPolicy.fileNameFor(mime))
        FileOutputStream(outFile).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, AttachmentPolicy.IMAGE_JPEG_QUALITY, out)) {
                return null
            }
        }
        return StagedAttachment(
            file = outFile,
            kind = BookTransactionAttachmentEntity.KIND_IMAGE,
            mime = mime,
            sizeBytes = outFile.length()
        )
    }

    private fun exifRotateFromUri(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            openInput(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return rotateByExif(bitmap, orientation)
    }

    private fun rotateByExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        return if (rotated != bitmap) rotated else bitmap
    }

    private fun scaleToLongEdge(bitmap: Bitmap, targetLongEdge: Int): Bitmap {
        val longEdge = maxOf(bitmap.width, bitmap.height)
        if (longEdge <= targetLongEdge) return bitmap
        val scale = targetLongEdge.toFloat() / longEdge
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    companion object {
        const val DIR_NAME = "attachments"
    }
}
