package com.example.focusreminder.notifications.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.NotificationRuleEntity
import java.util.UUID
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NotificationRuleViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container
        .notificationDraftRepository

    val rules: StateFlow<List<NotificationRuleEntity>> = repository.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(
        id: Long,
        name: String,
        packageName: String?,
        senderKeyword: String?,
        bodyKeyword: String?,
        amountRegex: String?,
        merchantRegex: String?,
        typeHint: String,
        accountType: String?,
        categoryName: String?,
        priority: Int,
        enabled: Boolean
    ) {
        viewModelScope.launch {
            repository.saveRule(
                NotificationRuleEntity(
                    id = id,
                    name = name,
                    packageName = packageName,
                    senderKeyword = senderKeyword,
                    bodyKeyword = bodyKeyword,
                    amountRegex = amountRegex,
                    merchantRegex = merchantRegex,
                    typeHint = typeHint,
                    accountType = accountType,
                    categoryName = categoryName,
                    priority = priority,
                    enabled = enabled,
                    builtIn = false,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    syncId = UUID.randomUUID().toString()
                )
            )
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.deleteRule(id) }
    }

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setRuleEnabled(id, enabled) }
    }
}
