package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class CombatTargetingAndAutoSalvoTest {

    @Test fun stepClampsWideVrAimEnvelopeTo165() {
        val g = Game()
        g.start(GameChapter.PASS)
        g.step(1f / 60f, 1.52f, -1.48f, false)
        assertEquals(1.52f, g.aimX, 1e-6f)
        assertEquals(-1.48f, g.aimY, 1e-6f)

        g.step(1f / 60f, 3.2f, -2.9f, false)
        assertEquals(1.65f, g.aimX, 0f)
        assertEquals(-1.65f, g.aimY, 0f)

        g.step(1f / 60f, Float.NaN, Float.POSITIVE_INFINITY, false)
        assertEquals(1.65f, g.aimX, 0f)
        assertEquals(-1.65f, g.aimY, 0f)
    }

    @Test fun wideAngleHighAndLowMissilesStayTargetableToT094AndLateLocksIntercept() {
        for (eyeAssisted in listOf(false, true)) {
            val g = Game()
            g.start(GameChapter.PASS)
            val dt = 1f / 120f
            g.step(dt, 0f, 0f, false)

            // Spawn high-arcing and low/wide missiles whose trajectories swing well outside |nx|,|ny| = 1.04f.
            val highEmitter = GameObject(9001, TURRET, 2.0f, 2, 0).apply {
                place(13.5f, 8.8f, -26f) // nx ~ 1.17, ny ~ 1.26 before +2.6m missile lift!
            }
            val lowEmitter = GameObject(9002, TURRET, 2.0f, 2, 1).apply {
                place(-13.2f, -9.2f, -25f) // nx ~ -1.19, ny ~ -1.37
            }
            g.fire(highEmitter, missile = true)
            g.fire(lowEmitter, missile = false)

            var maxAbsNxSeen = 0f
            var maxAbsNySeen = 0f
            var highTargetableAt094 = false
            var lowTargetableAt094 = false

            // Step passively until the faster fireball reaches progress >= 0.94, verifying both
            // stay continuously targetable even while arcing beyond 1.04f.
            while (true) {
                g.step(dt, 0f, 0f, false, auto = false, eyeAssisted = eyeAssisted)
                val missiles = g.objects.filter { it.kind == MISSILE || it.kind == FIREBALL }
                assertEquals("ordnance expired prematurely", 2, missiles.size)
                for (m in missiles) {
                    maxAbsNxSeen = max(maxAbsNxSeen, abs(m.nx))
                    maxAbsNySeen = max(maxAbsNySeen, abs(m.ny))
                    if (m.progress <= .945f) {
                        assertTrue(
                            "lost targetable at progress=${m.progress}, z=${m.z}, nx=${m.nx}, ny=${m.ny}",
                            m.targetable
                        )
                    }
                    if (m.kind == FIREBALL && m.progress in .935f.. .948f) {
                        lowTargetableAt094 = m.targetable
                    }
                }
                val fireball = missiles.first { it.kind == FIREBALL }
                if (fireball.progress >= .94f) break
            }
            assertTrue("expected wide horizontal arc > 1.04, got $maxAbsNxSeen", maxAbsNxSeen > 1.08f)
            assertTrue("expected high/low vertical arc > 1.04, got $maxAbsNySeen", maxAbsNySeen > 1.15f)
            assertTrue("low/wide fireball was not targetable at t=0.94", lowTargetableAt094)

            // Verify the high missile ALSO stays targetable all the way to t = 0.94.
            val g2 = Game()
            g2.start(GameChapter.PASS)
            g2.step(dt, 0f, 0f, false)
            g2.fire(highEmitter, missile = true)
            while (true) {
                g2.step(dt, 0f, 0f, false, auto = false, eyeAssisted = eyeAssisted)
                val m = g2.objects.single { it.kind == MISSILE }
                if (m.progress >= .94f) {
                    highTargetableAt094 = m.targetable
                    break
                }
            }
            assertTrue("high/wide missile was not targetable at t=0.94", highTargetableAt094)

            // Now prove late manual sweep-lock at progress = 0.89 with slightly imperfect aim
            // locks via widened ordnance tolerance and destroys the close missile before impact!
            val g3 = Game()
            g3.start(GameChapter.PASS)
            g3.step(dt, 0f, 0f, false)
            g3.fire(highEmitter, missile = true)
            g3.step(dt, 0f, 0f, false, auto = false, eyeAssisted = eyeAssisted)
            while (g3.objects.single { it.kind == MISSILE }.progress < .89f) {
                g3.step(dt, 0f, 0f, false, auto = false, eyeAssisted = eyeAssisted)
            }
            val closeMissile = g3.objects.single { it.kind == MISSILE }
            assertTrue(closeMissile.targetable)
            // Offset aim slightly to exercise the widened incoming-ordnance magnetism cone.
            val aimOffset = if (eyeAssisted) .14f else .10f
            g3.step(dt, closeMissile.nx - aimOffset, closeMissile.ny + aimOffset, true, false, eyeAssisted)
            assertEquals("failed to lock incoming missile with offset=$aimOffset (eye=$eyeAssisted)", 1, g3.lockCount)
            // Release salvo immediately
            g3.step(dt, closeMissile.nx, closeMissile.ny, false, false, eyeAssisted)
            assertEquals(0, g3.lockCount)
            repeat(40) { g3.step(dt, 0f, 0f, false, false, eyeAssisted) }
            assertTrue("close missile was not intercepted in time", g3.objects.none { it.kind == MISSILE })
            assertEquals("player took hit despite late lock @ t=0.89", 0, g3.hits)
            assertEquals(5, g3.hp)
        }
    }

    @Test fun wideEnemiesAreTargetableWithoutInflatingCountedDenominator() {
        val g = Game()
        g.start(GameChapter.PASS)
        g.step(1f / 60f, 0f, 0f, false)
        assertFalse(g.fought)

        val wideDrone = g.actor(DRONE, 40, 2.2f, 1f / 60f, hp = 1, stamp = 99)
        wideDrone.place(12.5f, 5.2f, -20f) // nx ~ 1.40 (> 1.04, <= 1.68), ny ~ 0.97
        g.target(wideDrone)
        assertTrue("wide VR enemy should be targetable", wideDrone.targetable)
        assertFalse("wide peripheral enemy must not inflate counted denominator", wideDrone.counted)
        assertFalse(g.fought)
    }

    @Test fun autoSalvoInterceptsIncomingMissilesWithZeroHitsEvenWhenGazeIsZeroZero() {
        // 1) Multi-angle synthetic barrage (high, low, far-left, far-right) with gaze pinned at (0, 0).
        val barrage = Game()
        barrage.start(GameChapter.PASS)
        val dt = 1f / 60f
        barrage.step(dt, 0f, 0f, false, auto = true)
        val emitters = listOf(
            Triple(14f, 8.5f, -28f),
            Triple(-14f, 7.8f, -26f),
            Triple(12.5f, -7.2f, -24f),
            Triple(-11.8f, -6.8f, -22f)
        )
        emitters.forEachIndexed { idx, (x, y, z) ->
            val src = GameObject(9100 + idx, TURRET, 2.2f, 2, idx).apply { place(x, y, z) }
            barrage.fire(src, missile = idx % 2 == 0)
        }
        var breaks = 0
        barrage.onCue = { if (it == GameCue.BREAK) breaks++ }
        barrage.step(dt, 0f, 0f, firing = false, auto = true)
        assertEquals(4, barrage.objects.count { it.kind == MISSILE || it.kind == FIREBALL })
        repeat(4 * 60) {
            barrage.step(dt, 0f, 0f, firing = false, auto = true)
        }
        assertTrue("all 4 off-axis projectiles must be intercepted, got $breaks", breaks >= 4)
        assertTrue(barrage.objects.none { it.kind == MISSILE || it.kind == FIREBALL })
        assertEquals("player took damage with auto=true at gaze (0,0)", 0, barrage.hits)
        assertEquals(5, barrage.hp)

        // 2) Real campaign combat waves in PASS (45..95s) and escort torpedoes in FROST (1095..1155s)
        //    with gaze strictly fixed at (0, 0) and auto = true.
        val pass = Game()
        pass.start(GameChapter.PASS)
        while (pass.time < 95f && !pass.menu) {
            pass.step(dt, 0f, 0f, firing = false, auto = true)
        }
        assertEquals("took hits in PASS with auto=true and gaze=(0,0)", 0, pass.hits)
        assertEquals(5, pass.hp)

        val escort = Game()
        escort.start(GameChapter.FROST)
        while (escort.time < 1155f && !escort.menu) {
            escort.step(dt, 0f, 0f, firing = false, auto = true)
        }
        assertEquals("player took hits in FROST with auto=true and gaze=(0,0)", 0, escort.hits)
        assertEquals("escort calf took torpedo hit with auto=true and gaze=(0,0)", 5, escort.escortHp)
    }

    @Test fun autoSalvoNeverJamsWhenFiringStaysStuckTrueOrAcrossSceneTransitions() {
        val dt = 1f / 60f

        // 1) Stuck firing=true (e.g. resting hand pinch in lap) against heavy multi-HP boss armor:
        //    auto must still release salvos repeatedly instead of jamming forever at 8 locks!
        val boss = Game()
        boss.start(GameChapter.FURNACE)
        repeat(39 * 30) { boss.step(1f / 30f, boss.demoAimX, boss.demoAimY, false, true) }
        var salvosWhileStuckFiring = 0
        boss.onCue = {
            if (it == GameCue.VOLLEY || it == GameCue.SHOT) salvosWhileStuckFiring++
        }
        repeat(5 * 60) {
            val target = boss.objects.firstOrNull { (it.kind == COVER || it.kind == CORE) && it.targetable }
            boss.step(dt, target?.nx ?: 0f, target?.ny ?: 0f, firing = true, auto = true)
            assertTrue("assisted flag dropped while auto=true", boss.assisted)
        }
        assertTrue(
            "auto jammed with firing=true; expected >= 3 auto-released salvos, got $salvosWhileStuckFiring",
            salvosWhileStuckFiring >= 3
        )
        assertEquals("took missile hit while firing=true & auto=true", 0, boss.hits)

        // 2) Transition across cinematic cut (ABYSS eye pass 264..277s) AND listening section
        //    (MIRROR calf song -> FROST chapter transition 1086..1105s) while firing=true was held:
        //    combat state must reset cleanly so frame-1 post-transition locking & auto-salvo work!
        val cut = Game()
        cut.start(GameChapter.ABYSS)
        while (cut.time < 263.6f) cut.step(1f / 30f, cut.demoAimX, cut.demoAimY, false, true)
        // Hold firing=true right into and across the 264..277s cinematic eye pass.
        while (cut.time < 277.05f) {
            val pick = cut.objects.firstOrNull { it.targetable }
            cut.step(dt, pick?.nx ?: 0f, pick?.ny ?: 0f, firing = true, auto = true)
        }
        assertFalse(cut.cinematic)
        assertEquals(0, cut.lockCount)
        var postCinematicLocks = 0
        var postCinematicReleases = 0
        cut.onCue = {
            if (it == GameCue.LOCK) postCinematicLocks++
            if (it == GameCue.SHOT || it == GameCue.VOLLEY) postCinematicReleases++
        }
        while (cut.time < 293f) {
            val pick = cut.objects.firstOrNull { it.targetable && it.hp > it.lockCount + it.enRoute }
            cut.step(dt, pick?.nx ?: 0f, pick?.ny ?: 0f, firing = true, auto = true)
        }
        assertTrue("failed to lock after cinematic transition: $postCinematicLocks", postCinematicLocks >= 4)
        assertTrue("failed to auto-release after cinematic transition: $postCinematicReleases", postCinematicReleases >= 1)

        // 3) Listening -> chapter transition (MIRROR whale song 1086..1095s -> FROST combat):
        val songToCombat = Game()
        songToCombat.start(GameChapter.MIRROR)
        while (songToCombat.time < 1086f) {
            songToCombat.step(1f / 30f, songToCombat.demoAimX, songToCombat.demoAimY, false, true)
        }
        var sawListening = false
        while (songToCombat.time < 1095.1f) {
            val glint = songToCombat.objects.firstOrNull { it.kind == WAKE && it.slot == 3 }
            songToCombat.step(dt, glint?.nx ?: 0f, glint?.ny ?: 0f, firing = true, auto = true)
            if (songToCombat.listening) sawListening = true
        }
        assertTrue(sawListening)
        assertEquals(GameChapter.FROST, songToCombat.chapter)
        var postSongLocks = 0
        var postSongReleases = 0
        songToCombat.onCue = {
            if (it == GameCue.LOCK) postSongLocks++
            if (it == GameCue.SHOT || it == GameCue.VOLLEY) postSongReleases++
        }
        while (songToCombat.time < 1106f) {
            val pick = songToCombat.objects.firstOrNull { it.targetable && it.hp > it.lockCount + it.enRoute }
            songToCombat.step(dt, pick?.nx ?: 0f, pick?.ny ?: 0f, firing = false, auto = true)
        }
        assertTrue("failed to lock after listening transition: $postSongLocks", postSongLocks >= 2)
        assertTrue("failed to auto-release after listening transition: $postSongReleases", postSongReleases >= 1)
        assertEquals(5, songToCombat.escortHp)
    }
}
