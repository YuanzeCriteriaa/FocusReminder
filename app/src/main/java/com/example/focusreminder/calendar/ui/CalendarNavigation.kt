package com.example.focusreminder.calendar.ui

import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CalendarNavigation {
    private val _requestedDate = MutableStateFlow<LocalDate?>(null)
    val requestedDate: StateFlow<LocalDate?> = _requestedDate.asStateFlow()

    fun request(date: LocalDate?) {
        _requestedDate.value = date
    }

    fun consume() {
        _requestedDate.value = null
    }
}
