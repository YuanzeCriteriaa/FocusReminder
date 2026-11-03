package com.example.focusreminder.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ShellNavigation {
    private val _requestedRoute = MutableStateFlow<String?>(null)
    val requestedRoute: StateFlow<String?> = _requestedRoute.asStateFlow()

    fun request(route: String?) {
        _requestedRoute.value = route
    }

    fun consume() {
        _requestedRoute.value = null
    }
}
