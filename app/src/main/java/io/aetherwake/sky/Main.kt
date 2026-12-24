package io.aetherwake.sky

import io.aetherwake.sky.content.HomeStage
import io.aetherwake.sky.content.specimenWindow
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        val gallery = specimenWindow()
        DefaultStage {
            PicoTheme {
                HomeStage(gallery.value)
            }
        }
    }

