package io.aetherwake.sky.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import io.aetherwake.sky.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
