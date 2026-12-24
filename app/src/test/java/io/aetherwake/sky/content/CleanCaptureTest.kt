package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CleanCaptureTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun parseCleanFlagCoversEmptyAllHudOnlyAndRejectsInvalidContent() {
        val missing = File(folder.root, "capture-clean")
        assertEquals(CleanMode.OFF, CaptureFlags.parseClean(missing))

        val empty = File(folder.root, "empty").apply { createNewFile() }
        assertEquals(CleanMode.ALL, CaptureFlags.parseClean(empty))

        val all = File(folder.root, "all").apply { writeText("  ALL \n") }
        assertEquals(CleanMode.ALL, CaptureFlags.parseClean(all))

        val hudOnly = File(folder.root, "hud-only").apply { writeText("hud-only\n") }
        assertEquals(CleanMode.HUD_ONLY, CaptureFlags.parseClean(hudOnly))

        val hud = File(folder.root, "hud").apply { writeText("HUD") }
        assertEquals(CleanMode.HUD_ONLY, CaptureFlags.parseClean(hud))

        for (bad in listOf("unknown", "all extra", "off", "a".repeat(65))) {
            val f = File(folder.root, "bad-${bad.length}-${bad.hashCode()}").apply { writeText(bad) }
            assertEquals("Expected OFF for $bad", CleanMode.OFF, CaptureFlags.parseClean(f))
        }
    }

    @Test fun cleanModeVisibilityMatrixMatchesContract() {
        assertFalse(CleanMode.OFF.hideHud)
        assertFalse(CleanMode.OFF.hideReticle)
        assertFalse(CleanMode.OFF.hideMarkers)

        assertTrue(CleanMode.HUD_ONLY.hideHud)
        assertTrue(CleanMode.HUD_ONLY.hideReticle)
        assertFalse(CleanMode.HUD_ONLY.hideMarkers)

        assertTrue(CleanMode.ALL.hideHud)
        assertTrue(CleanMode.ALL.hideReticle)
        assertTrue(CleanMode.ALL.hideMarkers)

        CaptureFlags.resetForTest()
        assertEquals(CleanMode.OFF, CaptureFlags.cleanMode)
    }
}
