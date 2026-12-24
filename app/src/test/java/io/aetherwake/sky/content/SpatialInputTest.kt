package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GameCue
import io.aetherwake.sky.GameKind
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SpatialInputTest {
    @Test fun rayProjectionCompensatesSeatedAndStandingEyeOffset() {
        val out = FloatArray(2)
        // User sits 0.48 m below FlightOrigin while looking straight at a target at (0, 0, -MARK_DEPTH).
        val eyeY = -0.48f
        val dy = -eyeY
        val dz = -SweepAim.MARK_DEPTH
        val len = sqrt(dy * dy + dz * dz)
        assertTrue(projectRayToAim(0f, eyeY, 0f, 0f, dy / len, dz / len, out))
        assertEquals(0f, out[0], 1e-4f)
        assertEquals(0f, out[1], 1e-4f)

        // Ray pointing behind the user must be rejected.
        assertFalse(projectRayToAim(0f, 0f, 0f, 0f, 0f, 0.5f, out))
    }

    @Test fun eyeFilterSmoothsJitterSnapsSaccadesHoldsBlinksAndTimesOutStaleData() {
        val f = EyeAimFilter()
        // Uninitialized timestamp == 0 must stay inactive.
        f.update(1f / 60f, 0.2f, 0.1f, true, 0L)
        assertFalse(f.active)

        // First real sample snaps immediately.
        f.update(1f / 60f, 0.30f, 0.20f, true, 100L)
        assertTrue(f.active)
        assertEquals(0.30f, f.x, 1e-5f)
        assertEquals(0.20f, f.y, 1e-5f)

        // Small micro-jitter during fixation is damped (< 50% of single-frame jump).
        f.update(1f / 60f, 0.34f, 0.20f, true, 116L)
        assertTrue(f.x in 0.305f..0.330f)

        // Fast saccade across the sky snaps rapidly (> 75% in one frame).
        f.update(1f / 60f, -0.70f, 0.40f, true, 133L)
        assertTrue(f.x < -0.45f)
        assertTrue(f.y > 0.32f)
        val beforeBlinkX = f.x
        val beforeBlinkY = f.y

        // Brief natural blink droop downward is rejected and held steady for < 220 ms.
        repeat(6) { i ->
            f.update(1f / 60f, beforeBlinkX, -0.95f, true, 150L + i * 16L)
            assertTrue(f.active)
            assertEquals(beforeBlinkY, f.y, 1e-5f)
        }

        // Stale unchanging timestamp falls back gracefully to inactive after > 350 ms.
        repeat(30) { f.update(1f / 60f, 0f, 0f, true, 230L) }
        assertFalse(f.active)
    }

    @Test fun handPinchTriggerUsesHysteresisAndReleasesOnTrackingLoss() {
        val p = HandPinchTrigger()
        assertFalse(p.update(1f / 60f, true, 0.50f, false, 0f))
        assertTrue(p.update(1f / 60f, true, 0.72f, false, 0f))
        // Hysteresis keeps pinch steady at 0.55 without false premature release.
        assertTrue(p.update(1f / 60f, true, 0.55f, false, 0f))
        // Drops cleanly below 0.42.
        assertFalse(p.update(1f / 60f, true, 0.38f, false, 0f))

        // Right hand alone also engages, and sustained tracking loss releases cleanly.
        assertTrue(p.update(1f / 60f, false, 0f, true, 0.85f))
        repeat(10) { p.update(1f / 60f, false, 0f, false, 0f) }
        assertFalse(p.pinched)
    }

    @Test fun postureHeightIgnoresSmallHeadMotionAndGlidesOnSeatedStandingSwitch() {
        val h = PostureHeight()
        h.reset(1.65f) // Started standing.
        // Normal 10 cm head bobbing in flight never moves originY.
        repeat(120) {
            assertEquals(0f, h.update(1f / 60f, 1.55f, inMenu = false), 0f)
        }
        assertEquals(1.65f, h.originY, 1e-5f)

        // Player sits down (-0.55 m to 1.10 m) mid-flight: holds briefly then glides smoothly.
        var moved = false
        repeat(240) {
            val dy = h.update(1f / 60f, 1.10f, inMenu = false)
            assertTrue(abs(dy) <= 0.72f / 60f + 1e-4f)
            if (dy != 0f) moved = true
        }
        assertTrue(moved)
        assertEquals(1.10f, h.originY, 0.02f)

        // Player stands back up (+0.58 m to 1.68 m) in menu: adapts smoothly to standing height.
        repeat(240) { h.update(1f / 60f, 1.68f, inMenu = true) }
        assertEquals(1.68f, h.originY, 0.02f)
    }

    @Test fun eyeTrackingOverridesIndirectPanelDragDuringPinchAndLocksDronesWithLapPinch() {
        val s = SweepAim()
        // Hover updates reticle before pinch when eye tracking is unavailable.
        s.hover(0.75f, 0.25f)
        s.sample(1f / 60f, 0f, 0f, trigger = false, eyeActive = false, handPinch = false)
        assertFalse(s.firing)
        assertTrue(s.x > 0.3f && s.y > 0.3f)

        // When live eye tracking IS active, an indirect 2D panel drag at (0.1, 0.9) triggers firing
        // without hijacking eye aim (-0.35, 0.22)!
        s.press(0.10f, 0.90f)
        s.sample(1f / 60f, -0.35f, 0.22f, trigger = false, eyeActive = true, handPinch = false)
        assertTrue(s.firing)
        assertEquals(-0.35f, s.x, 1e-5f)
        assertEquals(0.22f, s.y, 1e-5f)
        s.release()

        // Full combat loop: lap pinch (handPinch=true, zero panel touch) + live eye gaze sweeps & fires 4 drones!
        val g = Game()
        val cues = mutableListOf<GameCue>()
        g.start(GameChapter.PASS)
        val dt = 1f / 60f
        repeat(480) { g.step(dt, 0f, 0f, false) }
        g.onCue = { cues += it }
        val targets = g.objects.filter { it.targetable && it.kind == GameKind.DRONE }
        assertEquals(4, targets.size)
        targets.forEachIndexed { i, o ->
            // Simulate ~1 degree real eye-tracking calibration offset; eyeAssisted magnetism still locks cleanly.
            val eyeX = (o.nx + 0.04f).coerceIn(-1f, 1f)
            val eyeY = (o.ny - 0.04f).coerceIn(-1f, 1f)
            s.sample(dt, eyeX, eyeY, trigger = false, eyeActive = true, handPinch = true)
            g.step(dt, s.x, s.y, s.firing, auto = false, eyeAssisted = true)
            assertEquals(i + 1, g.lockCount)
        }
        // Release lap pinch -> launches 4-missile volley!
        s.sample(dt, 0f, 0f, trigger = false, eyeActive = true, handPinch = false)
        g.step(dt, s.x, s.y, s.firing, auto = false, eyeAssisted = true)
        assertEquals(1, cues.count { it == GameCue.VOLLEY })
        assertTrue(targets.all { it.enRoute == 1 })
    }
}
