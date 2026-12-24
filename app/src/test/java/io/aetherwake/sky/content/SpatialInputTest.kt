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

    @Test fun wideAngleRayProjectionAndEyeFilterReachPeripheralRangeUpTo165() {
        val out = FloatArray(2)
        // Looking ~34 deg sideways and ~22 deg upward reaches ~1.50 in normalized aim coordinates
        // (well past the legacy 1.0 panel edge) so high/wide incoming missiles can be targeted.
        val targetX = 1.50f * SweepAim.MARK_DEPTH * Game.SLOPE_X
        val targetY = 1.48f * SweepAim.MARK_DEPTH * Game.SLOPE_Y
        val targetZ = -SweepAim.MARK_DEPTH
        val len = sqrt(targetX * targetX + targetY * targetY + targetZ * targetZ)
        assertTrue(projectRayToAim(0f, 0f, 0f, targetX / len, targetY / len, targetZ / len, out))
        assertEquals(1.50f, out[0], 1e-4f)
        assertEquals(1.48f, out[1], 1e-4f)

        // Extreme rays beyond MAX_AIM (1.65) clamp cleanly to [-1.65, 1.65].
        val extremeX = 2.40f * SweepAim.MARK_DEPTH * Game.SLOPE_X
        val extremeY = -2.20f * SweepAim.MARK_DEPTH * Game.SLOPE_Y
        val extremeLen = sqrt(extremeX * extremeX + extremeY * extremeY + targetZ * targetZ)
        assertTrue(projectRayToAim(0f, 0f, 0f, extremeX / extremeLen, extremeY / extremeLen, targetZ / extremeLen, out))
        assertEquals(MAX_AIM, out[0], 1e-5f)
        assertEquals(-MAX_AIM, out[1], 1e-5f)

        // EyeAimFilter tracks peripheral saccades beyond 1.0 and clamps at MAX_AIM.
        val f = EyeAimFilter()
        f.update(1f / 60f, -1.52f, 1.44f, true, 100L)
        assertTrue(f.active)
        assertEquals(-1.52f, f.x, 1e-5f)
        assertEquals(1.44f, f.y, 1e-5f)

        f.update(1f / 60f, 2.20f, 2.10f, true, 116L)
        assertTrue(f.x <= MAX_AIM && f.y <= MAX_AIM)
        repeat(20) { i -> f.update(1f / 60f, 2.20f, 2.10f, true, 132L + i * 16L) }
        assertEquals(MAX_AIM, f.x, 1e-3f)
        assertEquals(MAX_AIM, f.y, 1e-3f)
    }

    @Test fun handPinchAutoUnsticksRestingLapHandInAutoModeAndRearmsWhenOpened() {
        val p = HandPinchTrigger()
        val dt = 0.05f

        // In manual mode (auto = false), a deliberate 3.5s pinch hold never drops prematurely.
        repeat(70) {
            assertTrue(p.update(dt, true, 0.78f, false, 0f, auto = false))
        }
        assertTrue(p.pinched)
        assertTrue(p.pinchDuration > 3.0f)
        p.reset()

        // In assisted mode (auto = true), a brief manual override pinch (< 2.4s) stays active...
        repeat(20) {
            assertTrue(p.update(dt, true, 0.78f, false, 0f, auto = true))
        }
        assertTrue(p.pinched)

        // ...but curled fingers resting continuously past 2.4s auto-release cleanly and stay unstuck!
        repeat(40) { p.update(dt, true, 0.78f, false, 0f, auto = true) }
        assertFalse(p.pinched)
        assertEquals(0f, p.pinchDuration, 0f)
        repeat(30) {
            assertFalse(p.update(dt, true, 0.78f, false, 0f, auto = true))
        }

        // Opening the fingers below RELEASE (0.42) re-arms manual pinch cleanly.
        assertFalse(p.update(dt, true, 0.25f, false, 0f, auto = true))
        assertTrue(p.update(dt, true, 0.80f, false, 0f, auto = true))
    }

    @Test fun deckGazeTrackerOpensWithEyeGlanceHighlightsExactSlotAndHoldsThroughBlinks() {
        val uv = FloatArray(2)
        // Ray straight through DeckBar center hits (u = 0.5, v = 0.5).
        val cLen = sqrt(DeckBar.CENTER_Y * DeckBar.CENTER_Y + DeckBar.CENTER_Z * DeckBar.CENTER_Z)
        assertTrue(projectRayToDeck(0f, 0f, 0f, 0f, DeckBar.CENTER_Y / cLen, DeckBar.CENTER_Z / cLen, uv))
        assertEquals(0.5f, uv[0], 1e-4f)
        assertEquals(0.5f, uv[1], 1e-4f)

        // Verify all 4 expanded slots map 1:1 to button centers across 900.dp.
        assertEquals(0, DeckBar.hitSlot(197f / 900f, 0.5f, expanded = true)) // 暂停 [129..265]
        assertEquals(1, DeckBar.hitSlot(373f / 900f, 0.5f, expanded = true)) // 自动齐射 [275..471]
        assertEquals(2, DeckBar.hitSlot(549f / 900f, 0.5f, expanded = true)) // 回正 [481..617]
        assertEquals(3, DeckBar.hitSlot(699f / 900f, 0.5f, expanded = true)) // 主菜单 [627..771]

        val tracker = DeckGazeTracker()
        val dt = 1f / 60f

        // 1. Straight-ahead combat head pose (headDirY = 0) never opens the deck accidentally.
        tracker.update(dt, inMenu = false, 0f, 0f, 0f, 0f, 0f, -1f, eyeActive = true,
            eyeX = 0f, eyeY = 0f, eyeZ = 0f, eyeDirX = 0f, eyeDirY = -0.44f, eyeDirZ = -0.90f)
        assertFalse(tracker.lookingDown)

        // 2. Gentle ~6 deg head nod (headDirY = -0.11) + eye glance onto Slot 1 ("自动齐射") opens
        //    the bar immediately, makes the gaze dot visible, and highlights Slot 1!
        val slot1OffsetX = (373f / 900f - 0.5f) * DeckBar.WIDTH_M
        val ex = slot1OffsetX
        val ey = DeckBar.CENTER_Y
        val ez = DeckBar.CENTER_Z
        val eLen = sqrt(ex * ex + ey * ey + ez * ez)
        repeat(6) {
            tracker.update(
                dt, inMenu = false,
                0f, 0f, 0f, 0f, -0.11f, -0.994f,
                eyeActive = true,
                eyeX = 0f, eyeY = 0f, eyeZ = 0f,
                eyeDirX = ex / eLen, eyeDirY = ey / eLen, eyeDirZ = ez / eLen
            )
        }
        assertTrue(tracker.lookingDown)
        assertTrue(tracker.gazeVisible)
        assertEquals(1, tracker.hoveredSlot)

        // 3. Brief upward eye jump / 200 ms blink keeps lookingDown open via 0.38s hold timer,
        //    then closes cleanly once the user looks back up to the sky for > 0.40s.
        repeat(12) {
            tracker.update(dt, inMenu = false, 0f, 0f, 0f, 0f, -0.05f, -0.998f,
                eyeActive = true, eyeX = 0f, eyeY = 0f, eyeZ = 0f, eyeDirX = 0f, eyeDirY = 0.05f, eyeDirZ = -0.998f)
        }
        assertTrue(tracker.lookingDown)
        repeat(20) {
            tracker.update(dt, inMenu = false, 0f, 0f, 0f, 0f, 0f, -1f,
                eyeActive = true, eyeX = 0f, eyeY = 0f, eyeZ = 0f, eyeDirX = 0f, eyeDirY = 0.05f, eyeDirZ = -0.998f)
        }
        assertFalse(tracker.lookingDown)
        assertEquals(-1, tracker.hoveredSlot)
    }

    @Test fun deckClickGatePreventsDoubleToggleAcrossLongPinchAndAllowsComposeClick() {
        val gate = DeckClickGate()
        val dt = 1f / 60f

        // Hold pinch/trigger for 0.05s, 0.35s, and 1.20s on Slot 1 ("自动齐射"):
        // hardware press triggers ONCE on press-down, suppresses weapons until release,
        // and blocks Compose's pointer-up .clickable even after a 1.2s hold!
        for (holdFrames in listOf(3, 21, 72)) {
            assertEquals(1, gate.update(dt, hoveredSlot = 1, hardwarePressed = true))
            assertTrue(gate.suppressingWeapon)
            repeat(holdFrames) {
                assertEquals(-1, gate.update(dt, hoveredSlot = 1, hardwarePressed = true))
                assertTrue(gate.suppressingWeapon)
                assertFalse(gate.allowComposeClick())
            }
            // Release finger -> weapon suppression ends, Compose pointer-up fires next frame -> BLOCKED!
            assertEquals(-1, gate.update(dt, hoveredSlot = 1, hardwarePressed = false))
            assertFalse(gate.suppressingWeapon)
            assertFalse(gate.allowComposeClick())
            // Wait past 0.45s post-release grace window -> ready for next intentional click.
            repeat(30) { gate.update(dt, hoveredSlot = 1, hardwarePressed = false) }
        }

        // Standalone Compose .clickable (e.g. emulator mouse / OS ray without hardware press) works once.
        assertTrue(gate.allowComposeClick())
        assertFalse(gate.allowComposeClick())
        repeat(30) { gate.update(dt, hoveredSlot = -1, hardwarePressed = false) }
        assertTrue(gate.allowComposeClick())
    }
}
