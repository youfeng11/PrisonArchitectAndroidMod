package com.paradoxplaza.prisonarchitect.patools

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GameApplication : Application() {
    override fun onCreate() {
        ReleaseSignature.enforce()
        super.onCreate()
    }
}
