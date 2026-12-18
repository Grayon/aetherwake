package io.aetherwake.sky

import java.util.Arrays
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spectator replay. Only Game.step and its input reads are inside each timer. */
class RouteBudgetTest {
    @Test fun fullRouteAtBothRefreshRates() {
        travel(72, 649_950, warmup = true)
        travel(72, 649_950)
        travel(90, 650_460)
    }

    private fun travel(hz: Int, expectedScore: Int, warmup: Boolean = false) {
        val g = Game()
        g.start()
        val dt = 1f / hz
        val times = LongArray(2100 * hz)
        val furnace = LongArray(131 * hz)
        var steps = 0
        var furnaceSteps = 0
        var total = 0L
        var peakObjects = 0
        while (!g.menu && steps < times.size) {
            val start = System.nanoTime()
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            val elapsed = System.nanoTime() - start
            times[steps++] = elapsed
            total += elapsed
            peakObjects = maxOf(peakObjects, g.objects.size)
            if (g.chapter == GameChapter.FURNACE) furnace[furnaceSteps++] = elapsed
        }
        assertEquals(GamePhase.WON, g.phase)
        assertEquals(2100f, g.time, 0f)
        assertEquals(times.size, steps)
        assertEquals(expectedScore, g.score)
        assertEquals(130 * hz, furnaceSteps)
        if (warmup) return

        times.sort()
        Arrays.sort(furnace, 0, furnaceSteps)
        val stepUs = total / (steps * 1000.0)
        println(String.format(Locale.ROOT,
            "ROUTE hz=%d seconds=2100 steps=%d score=%d stepUs=%.3f totalMs=%.3f " +
                "p50Ns=%d p99Ns=%d maxNs=%d furnaceP99Ns=%d peakObjects=%d",
            hz, steps, g.score, stepUs, total / 1e6, times[steps/2-1], times[steps*99/100-1],
            times.last(), furnace[furnaceSteps*99/100-1], peakObjects))
        // Bound sustained simulation cost. A single preempted step is diagnostic only.
        assertTrue("$hz Hz route averaged $stepUs us/step", stepUs < 100.0)
    }
}
