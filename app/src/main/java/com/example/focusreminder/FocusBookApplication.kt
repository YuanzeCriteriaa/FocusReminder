package com.example.focusreminder

import android.app.Application
import com.example.focusreminder.core.di.AppContainer

class FocusBookApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
