package com.orbitdesk.app.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.orbitdesk.app.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        android.system.Os.setenv("HOME", filesDir.absolutePath, true)
        android.system.Os.setenv("WLOG_LEVEL", "OFF", true)
        launch(::mainApp)
    }
}
