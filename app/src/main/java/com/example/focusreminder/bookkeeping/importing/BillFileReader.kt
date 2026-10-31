package com.example.focusreminder.bookkeeping.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader

class BillFileReader(private val context: Context) {

    data class ReadBillFile(
        val fileName: String,
        val fileType: BillFileType,
        val table: List<List<String>>
    )

    suspend fun read(uri: Uri, password: String? = null): ReadBillFile =
        withContext(Dispatchers.IO) {
            val fileName = queryDisplayName(uri) ?: "账单文件"
            val cacheDir = File(context.cacheDir, "bill_import").apply { mkdirs() }
            val inputFile = File(cacheDir, "input_${System.currentTimeMillis()}.tmp")
            try {
                copyUriToFile(uri, inputFile)
                val header = inputFile.inputStream().use { stream ->
                    val buffer = ByteArray(8)
                    val read = stream.read(buffer)
                    if (read <= 0) ByteArray(0) else buffer.copyOf(read)
                }
                when {
                    isZip(header) -> readZip(inputFile, cacheDir, fileName, password)
                    isOldXls(header) -> throw ImportFormatException(
                        "暂不支持旧版 .xls，请在微信/支付宝中导出 CSV 或 XLSX"
                    )

                    else -> {
                        val bytes = inputFile.readBytes()
                        val text = TextDecoder.decode(bytes)
                        ReadBillFile(fileName, BillFileType.CSV, CsvParser.parse(text))
                    }
                }
            } finally {
                inputFile.delete()
            }
        }

    private fun readZip(
        inputFile: File,
        cacheDir: File,
        fileName: String,
        password: String?
    ): ReadBillFile {
        val zipFile = try {
            ZipFile(inputFile, password?.toCharArray())
        } catch (error: ZipException) {
            throw mapZipError(error, password)
        }

        if (zipFile.isEncrypted && password.isNullOrBlank()) {
            throw ImportPasswordRequiredException("该 ZIP 已加密，请输入导出时设置的密码")
        }

        val headers = try {
            zipFile.fileHeaders.filter { !it.isDirectory }
        } catch (error: ZipException) {
            throw mapZipError(error, password)
        }

        // XLSX 也是 ZIP 容器，先按内部结构识别，避免误当成账单压缩包。
        val looksLikeXlsx = fileName.endsWith(".xlsx", ignoreCase = true) ||
            headers.any {
                it.fileName == "[Content_Types].xml" ||
                    it.fileName.startsWith("xl/")
            }
        if (looksLikeXlsx) {
            return ReadBillFile(
                fileName = fileName,
                fileType = BillFileType.XLSX,
                table = XlsxParser.read(inputFile.readBytes())
            )
        }

        val target = headers
            .filter { it.isXlsx() }
            .maxByOrNull { it.uncompressedSize }
            ?: headers
                .filter { it.isCsvLike() }
                .maxByOrNull { it.uncompressedSize }
            ?: headers.singleOrNull()
            ?: throw ImportFormatException("压缩包中没有找到 CSV 或 XLSX 账单")

        val entryFile = File(cacheDir, "entry_${System.currentTimeMillis()}.tmp")
        try {
            val bytes = try {
                zipFile.getInputStream(target).use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    copyLimited(input, output, MAX_EXTRACTED_BYTES)
                    output.toByteArray()
                }
            } catch (error: ZipException) {
                throw mapZipError(error, password)
            }
            val table = if (target.isXlsx()) {
                XlsxParser.read(bytes)
            } else {
                CsvParser.parse(TextDecoder.decode(bytes))
            }
            return ReadBillFile(fileName, BillFileType.ZIP, table)
        } finally {
            entryFile.delete()
        }
    }

    private fun mapZipError(error: ZipException, password: String?): Exception {
        return when (error.type) {
            ZipException.Type.WRONG_PASSWORD -> ImportPasswordWrongException(
                if (password.isNullOrBlank()) "该 ZIP 已加密，请输入密码" else "密码不正确，请重试"
            )

            ZipException.Type.UNKNOWN -> ImportFormatException("ZIP 解压失败：${error.message}")
            else -> ImportPasswordWrongException("无法读取加密 ZIP，请检查密码")
        }
    }

    private fun FileHeader.isXlsx(): Boolean = fileName.endsWith(".xlsx", ignoreCase = true)

    private fun FileHeader.isCsvLike(): Boolean =
        fileName.endsWith(".csv", ignoreCase = true) ||
            fileName.endsWith(".txt", ignoreCase = true)

    private fun copyUriToFile(uri: Uri, target: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw ImportFormatException("无法打开所选文件")
        input.use { source ->
            target.outputStream().use { output ->
                copyLimited(source, output, MAX_FILE_BYTES)
            }
        }
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw ImportFormatException("文件过大（上限 30 MB）")
            output.write(buffer, 0, read)
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun isZip(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 'P'.code.toByte() &&
            header[1] == 'K'.code.toByte()

    private fun isOldXls(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 0xD0.toByte() &&
            header[1] == 0xCF.toByte() &&
            header[2] == 0x11.toByte() &&
            header[3] == 0xE0.toByte()

    companion object {
        private const val MAX_FILE_BYTES = 30L * 1024 * 1024
        private const val MAX_EXTRACTED_BYTES = 30L * 1024 * 1024
    }
}
