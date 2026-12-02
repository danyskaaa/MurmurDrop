package com.example.voiceflow

import android.app.Application
import android.content.Context

class MurmurDropApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        android.util.Log.i("MurmurDrop", "Starting MurmurDrop $BUILD_LABEL")
        container = AppContainer(this)
    }
}

/** e.g. "0.2.0 (2) built 2026-12-01T22:40:00": shown in Settings and logged, to tell builds apart. */
const val BUILD_LABEL = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) built ${BuildConfig.BUILD_TIME}"

val Context.appContainer: AppContainer
    get() = (applicationContext as MurmurDropApp).container
