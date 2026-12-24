package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SmoothEmergenceTest {
    private data class Sample(
        val kind: GameKind,
        val slot: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val size: Float
    ) {
        val distance get() = sqrt(x * x + y * y + z * z).coerceAtLeast(.01f)
        val angularSize get() = size / distance
        val nx get() = x / max(.01f, -z * Game.SLOPE_X)
        val ny get() = y / max(.01f, -z * Game.SLOPE_Y)
    }

    private val majorKinds = setOf(
        WHALE, SHIP, BOW, STERN, ISLAND, ARCH, ICE, RUIN, CINDER, RAY, ECLIPSE
    )
    private val popCheckedKinds = setOf(
        WHALE, SHIP, RAY, ECLIPSE, ARCH, ISLAND
    )

    private fun isChapterCut(time: Float, dt: Float): Boolean {
        if (time <= dt * 2f || abs(time - 14f) <= dt * 1.5f || abs(time - 24f) <= dt * 1.5f) return true
        if (abs(time - Game.DURATION) <= dt * 1.5f) return true
        return GameChapter.entries.any { abs(time - it.start) <= dt * 1.5f }
    }

    @Test fun fullCampaignNeverPopsLargeActorsInForwardConeOrTeleportsMidCue() {
        val g = Game()
        g.start()
        val dt = 1f / 60f
        var prevTime = g.time
        var prev = g.objects.filter { it.kind in majorKinds }
            .associate { it.id to Sample(it.kind, it.slot, it.x, it.y, it.z, it.size) }

        while (!g.menu) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            if (g.menu) break
            val t = g.time
            val cut = isChapterCut(t, dt) || isChapterCut(prevTime, dt)
            val current = g.objects.filter { it.kind in majorKinds }
                .associate { it.id to Sample(it.kind, it.slot, it.x, it.y, it.z, it.size) }

            for ((id, s) in current) {
                val p = prev[id]
                if (p != null) {
                    if (!cut) {
                        val stepDist = sqrt((s.x - p.x).pow(2) + (s.y - p.y).pow(2) + (s.z - p.z).pow(2))
                        assertTrue(
                            "${s.kind}#${s.slot} (id=$id) teleported $stepDist m in 1 frame at t=$t",
                            stepDist <= 15f
                        )
                    }
                } else if (!cut && s.kind in popCheckedKinds) {
                    // Flagship splitting into BOW & STERN at 489.5 s is an explosion replacement, not a pop-in.
                    val inForwardCone = s.z < -1f && abs(s.nx) < 1.55f && abs(s.ny) < 1.55f
                    if (inForwardCone) {
                        assertTrue(
                            "${s.kind}#${s.slot} popped into forward view at t=$t with size=${s.size}m at (${s.x}, ${s.y}, ${s.z}), angular=${s.angularSize} rad",
                            s.angularSize <= .20f
                        )
                    }
                }
            }

            for ((id, p) in prev) {
                if (id in current || cut || p.kind !in popCheckedKinds) continue
                // At 489.5 s the 79 m flagship explodes and splits directly into BOW + STERN halves.
                if (p.kind == SHIP && p.slot == 1 && abs(t - 489.5f) < .1f &&
                    current.values.any { it.kind == BOW }
                ) continue
                val inForwardCone = p.z < -1f && abs(p.nx) < 1.45f && abs(p.ny) < 1.45f
                if (inForwardCone) {
                    assertTrue(
                        "${p.kind}#${p.slot} vanished abruptly in forward view at t=$t from size=${p.size}m at (${p.x}, ${p.y}, ${p.z}), angular=${p.angularSize} rad",
                        p.angularSize <= .22f
                    )
                }
            }

            prev = current
            prevTime = t
        }
        assertEquals(GamePhase.WON, g.phase)
    }

    @Test fun cloudPassWhaleAndFleetEmergeAndRecedeSmoothly() {
        val g = Game()
        g.start(GameChapter.PASS)
        val dt = 1f / 60f
        var firstWhaleAngle = Float.NaN
        var peakWhaleSize = 0f
        var lastWhaleAngle = Float.NaN
        var firstShipAngle = Float.NaN
        var lastShipAngle = Float.NaN

        while (!g.menu && g.time < 110f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            if (g.time < 95f) continue
            val w = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            if (w != null) {
                val angle = w.size / sqrt(w.x * w.x + w.y * w.y + w.z * w.z)
                if (firstWhaleAngle.isNaN()) firstWhaleAngle = angle
                peakWhaleSize = max(peakWhaleSize, w.size)
                lastWhaleAngle = angle
            }
            val s = g.objects.firstOrNull { it.kind == SHIP && it.slot == 3 }
            if (s != null) {
                val angle = s.size / sqrt(s.x * s.x + s.y * s.y + s.z * s.z)
                if (firstShipAngle.isNaN()) firstShipAngle = angle
                lastShipAngle = angle
            }
        }
        assertEquals(GameKun.LENGTH, peakWhaleSize, .01f)
        assertTrue("cloud whale popped in too large: $firstWhaleAngle", firstWhaleAngle < .08f)
        assertTrue("cloud whale popped out too large: $lastWhaleAngle", lastWhaleAngle < .08f)
        assertTrue("cloud fleet ship popped in too large: $firstShipAngle", firstShipAngle < .02f)
        assertTrue("cloud fleet ship popped out too large: $lastShipAngle", lastShipAngle < .02f)
    }

    @Test fun abyssCaptiveWhaleTugsAndPreFlagshipPassNeverPopOrJumpLanes() {
        val g = Game()
        g.start(GameChapter.ABYSS)
        val dt = 1f / 60f
        var prevWhale: Sample? = null
        val prevTugs = mutableMapOf<Int, Sample>()
        var sawPeelingTug6 = false
        var sawPeelingTug5 = false

        while (!g.menu && g.time < 363f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            val t = g.time
            val w = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            if (w != null) {
                val cur = Sample(w.kind, w.slot, w.x, w.y, w.z, w.size)
                val p = prevWhale
                if (p == null) {
                    assertTrue("whale popped in at t=$t: ${cur.angularSize}", cur.angularSize < .14f)
                } else {
                    val stepDist = sqrt((cur.x - p.x).pow(2) + (cur.y - p.y).pow(2) + (cur.z - p.z).pow(2))
                    assertTrue("whale jumped $stepDist m at t=$t", stepDist < 4f)
                }
                prevWhale = cur
            } else if (prevWhale != null) {
                assertTrue("whale popped out at t=$t: ${prevWhale!!.angularSize}", prevWhale!!.angularSize < .14f)
                prevWhale = null
            }

            // Verify tugboats glide across the 224 s (4->3) and 311 s (3->2) drops without 12 m lane snaps.
            val currentTugs = g.objects.filter { it.kind == SHIP && it.slot in 3..6 }
                .associate { it.slot to Sample(it.kind, it.slot, it.x, it.y, it.z, it.size) }
            for ((slot, cur) in currentTugs) {
                val p = prevTugs[slot]
                if (p != null) {
                    val stepDist = sqrt((cur.x - p.x).pow(2) + (cur.y - p.y).pow(2) + (cur.z - p.z).pow(2))
                    assertTrue("tug slot $slot jumped $stepDist m at t=$t", stepDist < 3.5f)
                }
            }
            if (t in 225f..228f && 6 in currentTugs) sawPeelingTug6 = true
            if (t in 312f..315f && 5 in currentTugs) sawPeelingTug5 = true
            prevTugs.clear()
            prevTugs.putAll(currentTugs)
        }
        assertTrue("expected tug #6 smooth peel-away after 224 s", sawPeelingTug6)
        assertTrue("expected tug #5 smooth peel-away after 311 s", sawPeelingTug5)
    }

    @Test fun polarFrontierShipsFreePodAndSkyGateEmergeAndExitSmoothly() {
        val g = Game()
        g.start(GameChapter.MEMORY)
        val dt = 1f / 60f
        var prevWhaleId = -1
        var prevWhale: Sample? = null
        var sawTwinCorvettes = false
        var sawHighPursuitWithFreeKun = false
        var sawSkyGatePylons = false
        var firstCorvetteAngle = Float.NaN
        var firstPursuitAngle = Float.NaN
        var firstGateShipAngle = Float.NaN

        while (!g.menu && g.time < 964.9f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            val t = g.time
            assertFalse("mid-flight score report must never appear at t=$t", g.showReport)

            val ships = g.objects.filter { it.kind == SHIP }
            if (t in 844f..865.5f) {
                val corvette = ships.firstOrNull { it.slot == 0 }
                if (corvette != null && firstCorvetteAngle.isNaN()) {
                    firstCorvetteAngle = corvette.size / sqrt(corvette.x * corvette.x + corvette.y * corvette.y + corvette.z * corvette.z)
                }
                if (ships.any { it.slot == 0 } && ships.any { it.slot == 2 }) sawTwinCorvettes = true
            }
            if (t in 868.5f..902.5f) {
                val pursuit = ships.firstOrNull { it.slot == 3 }
                if (pursuit != null && firstPursuitAngle.isNaN()) {
                    firstPursuitAngle = pursuit.size / sqrt(pursuit.x * pursuit.x + pursuit.y * pursuit.y + pursuit.z * pursuit.z)
                }
            }
            if (t in 924f..964.5f) {
                val command = ships.firstOrNull { it.slot == 1 }
                if (command != null && firstGateShipAngle.isNaN()) {
                    firstGateShipAngle = command.size / sqrt(command.x * command.x + command.y * command.y + command.z * command.z)
                }
                if (g.bossActive && g.objects.count { it.kind == ANCHOR && it.slot in 0..3 } == 4) {
                    sawSkyGatePylons = true
                }
            }

            val w = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            if (w != null) {
                val cur = Sample(w.kind, w.slot, w.x, w.y, w.z, w.size)
                if (ships.count { it.slot in 3..4 } == 2 && g.objects.count { it.kind == WHALE && it.slot in 1..3 } == 3) {
                    sawHighPursuitWithFreeKun = true
                }
                if (prevWhale != null && prevWhaleId == w.id) {
                    val stepDist = sqrt((cur.x - prevWhale.x).pow(2) + (cur.y - prevWhale.y).pow(2) + (cur.z - prevWhale.z).pow(2))
                    assertTrue("Polar pod Kun teleported $stepDist m at t=$t", stepDist < 4f)
                }
                prevWhaleId = w.id
                prevWhale = cur
            } else {
                prevWhaleId = -1
                prevWhale = null
            }
        }
        assertTrue("expected simultaneous twin corvettes in 08 北溟", sawTwinCorvettes)
        assertTrue("expected high-altitude pursuit over free Kun + 3 calves", sawHighPursuitWithFreeKun)
        assertTrue("expected 4 revolving Sky-Gate tether pylons", sawSkyGatePylons)
        assertTrue("twin corvette popped in too large: $firstCorvetteAngle", firstCorvetteAngle < .04f)
        assertTrue("pursuit ship popped in too large: $firstPursuitAngle", firstPursuitAngle < .03f)
        assertTrue("Sky-Gate command ship popped in too large: $firstGateShipAngle", firstGateShipAngle < .04f)
    }
}
