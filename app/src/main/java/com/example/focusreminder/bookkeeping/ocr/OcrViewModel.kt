package com.example.focusreminder.bookkeeping.ocr

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class OcrUiState(
    val processing: Boolean = false,
    val saving: Boolean = false,
    val thumbnail: Bitmap? = null,
    val result: CampusCardOcrResult? = null,
    val saved: Boolean = false,
    val duplicate: Boolean = false,
    val error: String? = null
)

class OcrViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FocusBookApplication
    private val repository = app.container.bookkeepingRepository
    private val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    )

    private val _state = MutableStateFlow(OcrUiState())
    val state: StateFlow<OcrUiState> = _state.asStateFlow()

    fun recognize(uri: Uri) {
        _state.value = OcrUiState(processing = true)
        viewModelScope.launch {
            val thumbnail = withContext(Dispatchers.IO) { decodeThumbnail(uri) }
            _state.update { it.copy(thumbnail = thumbnail) }
            runCatching { recognizeText(uri) }
                .onSuccess { rawText ->
                    val zone = ZoneId.systemDefault()
                    val parsed = withContext(Dispatchers.Default) {
                        CampusCardOcrParser.parse(rawText, System.currentTimeMillis(), zone)
                    }
                    _state.update {
                        it.copy(
                            processing = false,
                            result = parsed,
                            error = if (parsed.amountCents <= 0L) {
                                "没有识别到金额，请检查截图或手动填写"
                            } else {
                                null
                            }
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            processing = false,
                            error = "识别失败：${error.message ?: "未知错误"}"
                        )
                    }
                }
        }
    }

    fun save(
        typeHint: String,
        amountCents: Long,
        occurredAt: Long,
        merchant: String,
        categoryName: String?
    ) {
        val result = _state.value.result ?: return
        if (amountCents <= 0L) {
            _state.update { it.copy(error = "金额必须大于 0") }
            return
        }
        _state.update { it.copy(saving = true, error = null, duplicate = false) }
        viewModelScope.launch {
            val saved = repository.addOcrTransaction(
                typeHint = typeHint,
                amountCents = amountCents,
                occurredAt = occurredAt,
                merchant = merchant,
                categoryName = categoryName,
                accountType = if (typeHint == "TRANSFER") "BANK" else "CAMPUS_CARD",
                toAccountType = if (typeHint == "TRANSFER") "CAMPUS_CARD" else null,
                serial = result.serial,
                rawText = result.rawText
            )
            _state.update {
                it.copy(
                    saving = false,
                    saved = saved.inserted,
                    duplicate = saved.duplicate,
                    error = when {
                        saved.inserted -> null
                        saved.duplicate -> "已存在相同流水，未重复记账"
                        else -> "保存失败"
                    }
                )
            }
        }
    }

    fun reset() {
        _state.value = OcrUiState()
    }

    override fun onCleared() {
        recognizer.close()
        super.onCleared()
    }

    private suspend fun recognizeText(uri: Uri): String = suspendCancellableCoroutine { continuation ->
        val image = InputImage.fromFilePath(app, uri)
        recognizer.process(image)
            .addOnSuccessListener { text ->
                if (continuation.isActive) continuation.resume(text.text)
            }
            .addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
    }

    private fun decodeThumbnail(uri: Uri): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDimension / sampleSize > 1200) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }.getOrNull()
    }
}
