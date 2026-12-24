package io.aetherwake.sky.content

import io.aetherwake.sky.GameChapter
import org.junit.Assert.*
import org.junit.Test

class InstrumentViewTest {
    private val flight = Status(time = 120f, cinematic = false, chapter = GameChapter.PASS)
    private fun view(st: Status) = checkNotNull(instrumentView(true, false) { st })

    @Test fun hiddenReportCountersDoNotInvalidateLiveInstruments() {
        val stats = flight.copy(time = 121f, bestChain = 8, hits = 7, rate = 96, grade = "A",
            fought = true, songs = 3, replies = 2, report = true)
        assertEquals(view(flight), view(stats))
        assertNull(view(stats).summary)
        assertFalse(view(stats).report)
        assertEquals(121f, stats.time, 0f)
    }

    @Test fun activeFieldsAndAllIntertitleWindowsRemainObservable() {
        for (changed in listOf(flight.copy(objective = "fire"), flight.copy(hp = 4),
            flight.copy(score = 10), flight.copy(combo = 2), flight.copy(boss = .123f),
            flight.copy(danger = true), flight.copy(hurt = true), flight.copy(locks = 1),
            flight.copy(chapter = GameChapter.ABYSS), flight.copy(cinematic = true),
            flight.copy(escort = 2), flight.copy(assisted = true))) {
            assertNotEquals(view(flight), view(changed))
        }
        for (time in listOf(45f, 50.5f)) {
            assertEquals(time, view(flight.copy(time = time)).time, 0f)
        }
        // Only chapter-opening calligraphy banners observe clock; mid-flight credits/reports are gone.
        for (time in listOf(44.9f, 50.7f, 643f, 655f, 660f, 668.99f, 677f, 728f, 771f, 997f)) {
            assertEquals(0f, view(flight.copy(time = time)).time, 0f)
        }
        val chapter8 = flight.copy(chapter = GameChapter.MEMORY, time = 781.5f)
        assertEquals(781.5f, view(chapter8).time, 0f)
    }

    @Test fun pauseAndStageFailureRemoveTheHudWithoutMaskingRecovery() {
        var paused = false
        var recovery = false
        var reads = 0
        fun hud() = instrumentView(true, paused) { reads++; flight }
        val active = hud()
        val guard = StageGuard({ paused = true }, { recovery = true })
        guard.protect { error("stage failed in flight") }
        assertTrue(recovery)
        assertNotEquals(active, hud())
        assertNull(instrumentView(false, false) { error("hidden status") })
        assertEquals(1, reads)
    }
}
