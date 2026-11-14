package com.example.focusreminder.calendar.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** C 今日课表卡直达：请求日历双页 HorizontalPager 翻到指定页（0=日历，1=Outlook 课表）。 */
object CalendarPageNavigation {
    private val _requestedPage = MutableStateFlow<Int?>(null)
    val requestedPage: StateFlow<Int?> = _requestedPage.asStateFlow()

    fun request(page: Int) {
        _requestedPage.value = page
    }

    fun consume() {
        _requestedPage.value = null
    }
}
