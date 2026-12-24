package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Debug-only capture mode for clean trailer and roadshow footage.
 * Completely disabled unless the APK is debuggable; never affects release or demo builds.
 */
internal enum class CleanMode {
    OFF,
    HUD_ONLY,
    ALL;

    val hideHud get() = this != OFF
    val hideReticle get() = this != OFF
    val hideMarkers get() = this == ALL
}

internal object CaptureFlags {
    const val CLEAN_FILE = "capture-clean"
    const val SFX_FILE = "capture-sfx"
    const val SFX_OUTPUT = "voyage-sfx.awpc"

    @Volatile var cleanMode: CleanMode = CleanMode.OFF
        private set

    fun parseClean(file: File): CleanMode {
        if (!file.isFile) return CleanMode.OFF
        val length = file.length()
        if (length == 0L) return CleanMode.ALL
        if (length > 64L) return CleanMode.OFF
        val token = file.readText().trim().lowercase()
        return when (token) {
            "", "all" -> CleanMode.ALL
            "hud-only", "hud" -> CleanMode.HUD_ONLY
            else -> CleanMode.OFF
        }
    }

    fun refresh(context: Context): CleanMode {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val mode = if (debuggable) parseClean(File(context.filesDir, CLEAN_FILE)) else CleanMode.OFF
        cleanMode = mode
        return mode
    }

    internal fun resetForTest() {
        cleanMode = CleanMode.OFF
    }
}
