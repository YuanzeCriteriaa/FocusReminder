package com.example.focusreminder.bookkeeping.importing

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BillImportUiState {
    data object Idle : BillImportUiState
    data class Reading(val fileName: String) : BillImportUiState
    data class PasswordRequired(
        val fileName: String,
        val wrongPassword: Boolean = false
    ) : BillImportUiState

    data class Preview(val preview: ImportPreview) : BillImportUiState
    data object Importing : BillImportUiState
    data class Done(val outcome: ImportOutcome, val undone: Boolean = false) : BillImportUiState
    data class Error(val message: String) : BillImportUiState
}

class BillImportViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container.bookkeepingRepository
    private val reader = BillFileReader(application)
    private val zone = ZoneId.systemDefault()

    private val _state = MutableStateFlow<BillImportUiState>(BillImportUiState.Idle)
    val state: StateFlow<BillImportUiState> = _state.asStateFlow()

    val recentImports: StateFlow<List<ImportBatchView>> = repository.recentImports
        .map { batches ->
            batches.map { batch ->
                ImportBatchView(
                    id = batch.id,
                    fileName = batch.fileName,
                    source = batch.source,
                    importedAt = batch.importedAt,
                    insertedCount = batch.insertedCount,
                    duplicateCount = batch.duplicateCount,
                    skippedCount = batch.skippedCount,
                    invalidCount = batch.invalidCount,
                    undone = batch.undone
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var pendingUri: Uri? = null

    fun load(uri: Uri) {
        pendingUri = uri
        val name = displayName(uri) ?: "账单文件"
        _state.value = BillImportUiState.Reading(name)
        viewModelScope.launch {
            parseWithPassword(null)
        }
    }

    fun retryWithPassword(password: String) {
        _state.value = BillImportUiState.Reading(
            (state.value as? BillImportUiState.PasswordRequired)?.fileName ?: "账单文件"
        )
        viewModelScope.launch {
            parseWithPassword(password)
        }
    }

    fun confirmImport() {
        val preview = (state.value as? BillImportUiState.Preview)?.preview ?: return
        _state.value = BillImportUiState.Importing
        viewModelScope.launch {
            runCatching { repository.commitImport(preview) }
                .onSuccess { outcome ->
                    _state.value = BillImportUiState.Done(outcome)
                }
                .onFailure { error ->
                    _state.value = BillImportUiState.Error(error.message ?: "导入失败，请重试")
                }
        }
    }

    fun undoBatch(batchId: Long) {
        viewModelScope.launch {
            repository.undoImport(batchId)
            val current = state.value
            if (current is BillImportUiState.Done && current.outcome.batchId == batchId) {
                _state.value = current.copy(undone = true)
            }
        }
    }

    fun reset() {
        pendingUri = null
        _state.value = BillImportUiState.Idle
    }

    fun formatMoney(cents: Long): String =
        String.format(Locale.getDefault(), "%.2f", cents / 100.0)

    fun formatDateTime(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(zone)
            .format(DateTimeFormatter.ofPattern("M-d HH:mm", Locale.getDefault()))

    private suspend fun parseWithPassword(password: String?) {
        val uri = pendingUri ?: run {
            _state.value = BillImportUiState.Error("未选择文件")
            return
        }
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val file = reader.read(uri, password)
                val parsed = BillParser.parse(file.table, file.fileName, file.fileType, zone)
                repository.previewImport(parsed)
            }
        }

        result.onSuccess { preview ->
            _state.value = BillImportUiState.Preview(preview)
        }.onFailure { error ->
            val currentName = (state.value as? BillImportUiState.Reading)?.fileName
                ?: (state.value as? BillImportUiState.PasswordRequired)?.fileName
                ?: "账单文件"
            _state.value = when (error) {
                is ImportPasswordRequiredException -> BillImportUiState.PasswordRequired(
                    fileName = currentName,
                    wrongPassword = false
                )

                is ImportPasswordWrongException -> BillImportUiState.PasswordRequired(
                    fileName = currentName,
                    wrongPassword = true
                )

                else -> BillImportUiState.Error(error.message ?: "无法解析账单文件")
            }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(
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
