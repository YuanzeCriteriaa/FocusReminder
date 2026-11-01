package com.example.focusreminder.notifications.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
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

    val pending: StateFlow<List<PaymentDraftEntity>> = repository.pendingDrafts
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
            val count = repository.confirmAll()
            _message.value = "已确认 $count 笔草稿"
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
