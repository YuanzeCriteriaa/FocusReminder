package com.example.focusreminder.notifications.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.PaymentDraftEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NotificationDraftViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container
        .notificationDraftRepository
    private val bookkeepingRepository = (application as FocusBookApplication).container
        .bookkeepingRepository

    val pending: StateFlow<List<PaymentDraftEntity>> = repository.pendingDrafts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<BookCategoryEntity>> = bookkeepingRepository.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun confirm(id: Long) {
        viewModelScope.launch {
            _message.value = repository.confirmDraft(id)
        }
    }

    fun ignore(id: Long) {
        viewModelScope.launch { repository.ignoreDraft(id) }
    }

    fun confirmAll() {
        viewModelScope.launch {
            val result = repository.confirmAll()
            _message.value = if (result.skippedEdited > 0) {
                "已确认 ${result.confirmed} 笔，跳过 ${result.skippedEdited} 笔已修改草稿"
            } else {
                "已确认 ${result.confirmed} 笔草稿"
            }
        }
    }

    fun saveDraft(
        id: Long,
        typeHint: String,
        amountCents: Long,
        merchant: String,
        occurredAt: Long,
        accountType: String?,
        categoryName: String?,
        note: String?,
        confirm: Boolean
    ) {
        viewModelScope.launch {
            val updated = repository.updateDraft(
                id = id,
                typeHint = typeHint,
                amountCents = amountCents,
                merchant = merchant,
                occurredAt = occurredAt,
                accountType = accountType,
                categoryName = categoryName,
                note = note
            )
            if (!updated) {
                _message.value = "草稿已不在待确认状态"
                return@launch
            }
            _message.value = if (confirm) {
                repository.confirmDraft(id) ?: "草稿已不在待确认状态"
            } else {
                "草稿已保存"
            }
        }
    }

    fun ignoreAll() {
        viewModelScope.launch {
            val count = repository.ignoreAll()
            _message.value = "已忽略 $count 笔草稿"
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
