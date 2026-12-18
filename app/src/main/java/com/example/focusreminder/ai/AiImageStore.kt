package com.example.focusreminder.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * AI 对话图片存储与本地离线中文 OCR 引擎（v2.14.0）：
 * - 持久化目录：filesDir/ai_images/，图片统一 EXIF 旋转矫正并压缩为长边 1280px JPEG（q80）；
 * - 拍照临时目录：cacheDir/ai_camera/，压缩转存后立即删除临时文件；
 * - 支持 Base64 Data URI 编码（视觉模型直传）与 ML Kit 中文离线 OCR（纯文本模型兼容）。
 */
class AiImageStore(context: Context) {

    private val appContext = context.applicationContext

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    val imagesDir: File
        get() = File(appContext.filesDir, DIR_IMAGES).apply { mkdirs() }

    private val cameraCacheDir: File
        get() = File(appContext.cacheDir, DIR_CAMERA_CACHE).apply { mkdirs() }

    fun fileFor(fileName: String): File = File(imagesDir, fileName)

    fun newTempCameraFile(): File = File(cameraCacheDir, "cam_${AiImagePolicy.newFileName()}")

    fun contentUriFor(file: File): Uri =
        FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)

    /** 从相册/系统选择器 URI 压缩落盘至 filesDir/ai_images/，返回文件名。 */
    suspend fun stageFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInput(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val decoded = openInput(uri)?.use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().apply {
                        inSampleSize = AiImagePolicy.sampleSizeFor(
                            bounds.outWidth,
                            bounds.outHeight,
                            AiImagePolicy.STORAGE_LONG_EDGE
                        )
                    }
                )
            } ?: return@runCatching null

            val oriented = exifRotateFromUri(uri, decoded)
            val scaled = scaleToLongEdge(oriented, AiImagePolicy.STORAGE_LONG_EDGE)
            saveAsJpeg(scaled)
        }.getOrNull()
    }

    /** 从拍照临时文件压缩落盘至 filesDir/ai_images/，完成后清理临时文件。 */
    suspend fun stageFromCameraFile(tempFile: File): String? = withContext(Dispatchers.IO) {
        try {
            if (!tempFile.isFile || tempFile.length() <= 0L) return@withContext null
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                val decoded = BitmapFactory.decodeFile(
                    tempFile.absolutePath,
                    BitmapFactory.Options().apply {
                        inSampleSize = AiImagePolicy.sampleSizeFor(
                            bounds.outWidth,
                            bounds.outHeight,
                            AiImagePolicy.STORAGE_LONG_EDGE
                        )
                    }
                ) ?: return@runCatching null

                val orientation = runCatching {
                    ExifInterface(tempFile.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                val oriented = rotateByExif(decoded, orientation)
                val scaled = scaleToLongEdge(oriented, AiImagePolicy.STORAGE_LONG_EDGE)
                saveAsJpeg(scaled)
            }.getOrNull()
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /** 读取落盘图片为 OpenAI Vision 兼容的 Base64 Data URI。 */
    suspend fun readAsBase64DataUri(fileName: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = fileFor(fileName)
            if (!file.isFile || file.length() <= 0L) return@runCatching null
            val bytes = file.readBytes()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/jpeg;base64,$encoded"
        }.getOrNull()
    }

    /** 调用 ML Kit 中文模型离线识别落盘图片文字。 */
    suspend fun recognizeTextOffline(fileName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = fileFor(fileName)
            require(file.isFile && file.length() > 0L) { "图片文件不存在" }
            suspendCancellableCoroutine { continuation ->
                val image = InputImage.fromFilePath(appContext, Uri.fromFile(file))
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) {
                            continuation.resume(result.text.orEmpty().trim())
                        }
                    }
                    .addOnFailureListener { err ->
                        if (continuation.isActive) {
                            continuation.resumeWithException(err)
                        }
                    }
            }
        }
    }

    /** 按目标长边解码缩略图或全屏大图（阻塞，须在 IO 线程调用）。 */
    fun decodeBitmap(fileName: String, targetLongEdge: Int): Bitmap? {
        return runCatching {
            val file = fileFor(fileName)
            if (!file.isFile || file.length() <= 0L) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = AiImagePolicy.sampleSizeFor(
                        bounds.outWidth,
                        bounds.outHeight,
                        targetLongEdge
                    )
                }
            ) ?: return@runCatching null
            scaleToLongEdge(decoded, targetLongEdge)
        }.getOrNull()
    }

    fun deleteFiles(fileNames: Collection<String>) {
        fileNames.forEach { name ->
            if (name.isNotBlank()) {
                runCatching { fileFor(name).delete() }
            }
        }
    }

    private fun openInput(uri: Uri): InputStream? = appContext.contentResolver.openInputStream(uri)

    private fun saveAsJpeg(bitmap: Bitmap): String? {
        val fileName = AiImagePolicy.newFileName()
        val outFile = fileFor(fileName)
        FileOutputStream(outFile).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, AiImagePolicy.VISION_JPEG_QUALITY, out)) {
                runCatching { outFile.delete() }
                return null
            }
        }
        return if (outFile.length() > 0L) fileName else {
            runCatching { outFile.delete() }
            null
        }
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
        const val DIR_IMAGES = "ai_images"
        const val DIR_CAMERA_CACHE = "ai_camera"
    }
}
