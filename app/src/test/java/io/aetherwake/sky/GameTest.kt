package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GamePhase.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class GameTest {
    private fun Game.watch(dt: Float) = step(dt, demoAimX, demoAimY, false, true)

    @Test fun aimChangesImmediatelyWhileTheKeelCarriesThroughAReversal() {
        for (hz in listOf(30, 60, 72, 90, 120)) {
            val g = Game()
            val level = Game()
            g.start(GameChapter.PASS)
            level.start(GameChapter.PASS)
            val dt = 1f / hz
            fun fly(aim: Float) {
                g.step(dt, aim, 0f, false)
                level.step(dt, 0f, 0f, false)
            }
            val dock = g.dragon.x
            fly(1f)
            assertEquals(1f, g.aimX, 0f)
            assertTrue("keel jumped at $hz Hz", abs(g.dragon.x - dock) < .085f)
            assertTrue(g.turnIntent < -.28f)
            repeat((hz * .154f).roundToInt() - 1) { fly(1f) }
            val position = g.dragon.x
            val roll = g.dragon.roll
            assertTrue(position - level.dragon.x > .25f)
            assertTrue(roll < level.dragon.roll - .08f)
            assertTrue("bank drop at $hz Hz = ${level.dragon.y-g.dragon.y}",
                g.dragon.y < level.dragon.y - .025f)
            fly(-1f)
            assertEquals(-1f, g.aimX, 0f)
            assertTrue("premature reversal at $hz Hz", g.dragon.x > position)
            assertTrue(abs(g.dragon.roll - roll) < .13f)
            repeat(hz) { fly(-1f) }
            assertTrue(g.dragon.x < level.dragon.x - 1.25f)
            assertTrue(g.dragon.roll > level.dragon.roll + .14f)
            repeat(2 * hz) { fly(0f) }
            assertEquals(level.dragon.x, g.dragon.x, .001f)
            assertEquals(level.dragon.y, g.dragon.y, .001f)
            assertEquals(level.dragon.roll, g.dragon.roll, .001f)
            g.start(GameChapter.PASS)
            assertEquals(dock, g.dragon.x, .00001f)
        }
    }

    @Test fun whaleCablesReachTheKeelAndReleaseWithTheWinch() {
        val game = Game()
        game.start(GameChapter.ABYSS)
        val end = GameObject(-1, CHAIN, .1f)
        var tows = 0
        var winches = 0
        var cut = false
        while (game.time < 326f) {
            game.watch(.05f)
            val objects = game.objects
            for (line in objects.filter { it.kind == CHAIN }) {
                if (line.slot == 6) {
                    val winch = objects.single { it.kind == ANCHOR && it.slot == 6 }
                    assertFalse(winch.expired)
                    val pin = objects.single { it.kind == ANCHOR && it.slot == 5 }
                    assertEquals(pin.z, line.z2, .0001f)
                    winches++
                    continue
                }
                val pin = objects.single { it.kind == ANCHOR && it.slot == line.slot }
                assertEquals(pin.y, line.y, .0001f)
                val ship = objects.single { it.kind == SHIP && it.slot == 3 + line.slot }
                end.attach(ship, 0f, -.108f, .16f)
                assertEquals(end.x, line.x2, .0001f)
                assertEquals(end.y, line.y2, .0001f)
                assertEquals(end.z, line.z2, .0001f)
                assertTrue(line.y2 - line.y > 50f)
                tows++
            }
            if (winches > 0 && objects.none { it.kind == CHAIN && it.slot == 6 }) {
                assertFalse(objects.any { it.kind == ANCHOR && it.slot == 5 })
                cut = true
            }
        }
        assertTrue(tows > 5000 && winches > 80 && cut)
    }

    @Test fun theTwoHullBlastsKeepTheirOwnOriginsAfterAFatalHit() {
        val game=Game()
        game.start(GameChapter.FURNACE)
        val events=mutableListOf<GameKind>()
        game.onCue={ cue ->
            val target=game.sounding
            if(cue==GameCue.BREAK && target!=null && (target.kind==BOW || target.kind==STERN)) {
                assertTrue(target.z<0f)
                events.add(target.kind)
            }
        }
        while(game.time<490.2f && !game.menu)game.watch(1f/60)
        assertEquals(listOf(BOW,STERN),events)
        assertNull(game.sounding)
    }

    @Test fun anAttachedWinchSnapsOnceOnItsLastHit() {
        val game = Game()
        val events = mutableListOf<GameCue>()
        game.start(GameChapter.ABYSS)
        while (game.time < 227f) game.watch(.05f)
        val winch = game.objects.single { it.kind == ANCHOR && it.slot == 6 }
        assertTrue(game.objects.any { it.kind == CHAIN && it.fastenedTo === winch })
        game.onCue = {
            if(it==GameCue.SNAP || it==GameCue.HIT)assertSame(winch,game.sounding)
            events += it
        }
        repeat(winch.hp - 1) { game.hit(winch) }
        assertTrue(events.all { it == GameCue.HIT })
        game.hit(winch)
        game.hit(winch)
        assertEquals(1, events.count { it == GameCue.SNAP })
        assertFalse(events.contains(GameCue.BREAK))
        assertNull(game.sounding)
        game.onCue = { events += it }
        game.watch(.05f)
        assertFalse(game.objects.any { it.fastenedTo === winch })
        val idle = GameObject(2000, ANCHOR, 2.9f, 6, 6)
        repeat(idle.hp) { game.hit(idle) }
        assertEquals(GameCue.BREAK, events.last())
    }

    @Test fun muzzleTracksThePilotWhenAnEngineBanksOrRolls() {
        val gun = GameObject(101,TURRET,4.95f)
        val parent = GameObject(77,ECLIPSE,52f)
        parent.place(12f,-2.7f,-39f)
        parent.pitch=.38f
        parent.yaw=-.53f
        for (i in 0..63) {
            parent.roll=i*.1f
            gun.attach(parent,.782f,0f,.117f)
            gun.roll=parent.roll
            val scale=1f-.517f*gun.size/sqrt(gun.x*gun.x+gun.y*gun.y+gun.z*gun.z)
            gun.atEmitter { x,y,z ->
                assertEquals(gun.x*scale,x,.00001f)
                assertEquals(gun.y*scale,y,.00001f)
                assertEquals(gun.z*scale,z,.00001f)
            }
        }
        val core=GameObject(102,CORE,5.0f)
        core.place(0f,0f,-19f)
        core.yaw=(PI/2).toFloat()
        core.atEmitter { x,y,z ->
            assertEquals(2.43f,x,.00001f)
            assertEquals(0f,y,.00001f)
            assertEquals(-19f,z,.00001f)
        }
    }

    @Test fun fullLengthSpectatorUsesRealCombatAtMultipleRefreshRates() {
        for (fps in listOf(24, 72, 90)) {
            val g = Game()
            val chapters = linkedSetOf<GameChapter>()
            val kinds = mutableSetOf<GameKind>()
            val cues = mutableListOf<GameCue>()
            var reportSeconds = 0f
            var quietSeconds = 0f
            var peak = 0
            var eyePushes = 0
            var previous = 0f
            g.onCue = { cues += it }
            g.start()
            for (frame in 0..(Game.DURATION.toInt() + 3) * fps) {
                g.watch(1f / fps)
                chapters += g.chapter
                if (g.showReport) reportSeconds += 1f / fps
                val engaged = g.listening || g.beamWarning || g.objects.any { it.targetable }
                quietSeconds = if (engaged || g.cinematic) 0f else quietSeconds + 1f / fps
                assertTrue("lost the action near ${g.time}", quietSeconds < 18f)
                assertTrue(g.time >= previous)
                previous = g.time
                assertTrue(g.lockCount in 0..8 && g.hp in 0..5)
                assertTrue(g.storm in 0f..1f && g.dawn in 0f..1f)
                assertTrue(g.progress in 0f..1f && g.bossHp in 0f..1f)
                peak = max(peak, g.objects.size)
                if (frame % 10 == 0) {
                    val ids = mutableSetOf<Int>()
                    for (obj in g.objects) {
                        kinds += obj.kind
                        assertTrue(ids.add(obj.id))
                        assertTrue(obj.x.isFinite() && obj.y.isFinite() && obj.z.isFinite())
                        assertTrue(obj.size > 0f)
                        assertTrue(obj.lockCount in 0..8)
                        if (obj.kind == WHALE && obj.slot == 0 && g.eyePass > .95f) {
                            val eye = GameObject(-1, WAKE, .1f)
                            eye.attach(obj, GameKun.EYE_X, GameKun.EYE_Y, GameKun.EYE_Z)
                            if (obj.size >= 480f && -eye.z in 15f..24f && abs(eye.nx) < .8f) eyePushes++
                        }
                        if (obj.targetable) {
                            assertTrue(obj.hp > 0 && obj.z < -4f)
                            assertTrue(abs(obj.nx) <= 1.04f && abs(obj.ny) <= 1.04f)
                        }
                    }
                }
                if (g.phase == WON || g.phase == LOST) break
            }
            println("spectator ${fps}Hz: ${g.time}s, ${g.killRate}%, ${g.hits} hits, max ${g.bestChain}, peak $peak")
            assertEquals("failed at ${g.time}", WON, g.phase)
            assertEquals(2100f, g.time, 0f)
            assertEquals(GameChapter.entries.toList(), chapters.toList())
            assertEquals(8, g.bestChain)
            assertTrue(g.fought)
            assertTrue(g.killRate >= 90)
            assertTrue(reportSeconds in 14.9f..15.1f)
            assertTrue(peak < 80)
            assertTrue(eyePushes > 0)
            assertTrue(kinds.containsAll(listOf(WHALE, ARCH, BOW, STERN, MISSILE, WOUND, WAKE, COVER, CORE, CHAIN)))
            assertTrue(kinds.containsAll(listOf(ICE, RUIN, CINDER, RAY, ECLIPSE, JELLY, BEAM)))
            assertEquals(1, cues.count { it == GameCue.WIN })
            assertTrue(cues.count { it == GameCue.VOLLEY } > 55)
            assertTrue(cues.count { it == GameCue.WHALE } > 10)
        }
    }

    @Test fun aSingleLockExplainsReleaseAndDoesNotRequireEightTargets() {
        val g = Game()
        g.start(GameChapter.PASS)
        repeat(3 * 60) { g.step(1f / 60, 0f, 0f, false) }
        assertTrue(g.objective.contains("转头"))
        repeat(5 * 60) { g.step(1f / 60, 0f, 0f, false) }
        assertTrue(g.objective.contains("扳机") && g.objective.contains("拖动"))
        val target = g.objects.first { it.targetable && it.kind == DRONE }
        val cues = mutableListOf<GameCue>()
        g.onCue = { cues += it }
        repeat(4) { g.step(1f / 60, target.nx, target.ny, true) }
        assertEquals(1, g.lockCount)
        assertTrue(g.objective.contains("松开"))
        g.step(1f / 60, 0f, 0f, false)
        assertEquals(0, g.lockCount)
        assertEquals(1, cues.count { it == GameCue.LOCK })
        assertEquals(1, cues.count { it == GameCue.SHOT })
        assertEquals(1, target.enRoute)
        repeat(65) { g.step(1f / 60, 0f, 0f, false) }
        assertEquals(1, cues.count { it == GameCue.BREAK })
    }

    @Test fun triggerSweepReservesFourDifferentWingsAndReleasesThemTogether() {
        val g = Game()
        g.start(GameChapter.PASS)
        repeat(8 * 60) { g.step(1f / 60, 0f, 0f, false) }
        assertTrue(g.objects.any { it.kind == FIREBALL })
        assertTrue(g.objects.any { it.kind == MISSILE })
        val wings = g.objects.filter { it.kind == DRONE && it.targetable }
        val cues = mutableListOf<GameCue>()
        g.onCue = { cues += it }
        assertEquals(4, wings.size)
        for (o in wings) {
            repeat(4) { g.step(1f / 60, o.nx, o.ny, true) }
            assertEquals(1, o.lockCount)
        }
        assertTrue(g.locked)
        assertEquals(4, g.lockCount)
        assertFalse(g.objects.any { it.kind == BOLT })
        g.step(1f / 60, 0f, 0f, false)
        assertEquals(0, g.lockCount)
        assertEquals(4, g.bestChain)
        assertEquals(4, cues.count { it == GameCue.LOCK })
        assertEquals(1, cues.count { it == GameCue.VOLLEY })
        repeat(65) { g.step(1f / 60, 0f, 0f, false) }
        assertEquals(4, cues.count { it == GameCue.BREAK })
        assertEquals(100, g.killRate)
    }

    @Test fun heavyTargetCapsAtEightAndTappingOpenSkyFiresDirectly() {
        val g = Game()
        g.start(GameChapter.FURNACE)
        repeat(38 * 30) { g.watch(1f / 30) }
        val o = g.objects.first { it.kind == COVER }
        repeat(100) { g.step(1f / 30, o.nx, o.ny, true) }
        assertEquals(8, g.lockCount)
        g.step(.016f, o.nx, o.ny, false)
        assertEquals(0, g.lockCount)
        g.start(GameChapter.PASS)
        val cues = mutableListOf<GameCue>()
        g.onCue = { cues += it }
        g.step(.016f, 0f, 0f, true)
        g.step(.016f, 0f, 0f, false)
        assertEquals(1, cues.count { it == GameCue.SHOT })
        assertEquals(1, g.objects.count { it.kind == BOLT })
    }

    @Test fun assistedPilotWithDelayedGazeCanClearTheCampaign() = delayedPilot(true)

    @Test fun manualPilotCanClearTheCampaignBySweepingAndReleasing() = delayedPilot(false)

    private fun delayedPilot(automatic: Boolean) {
        val g = Game()
        val lag = ArrayDeque<Pair<Float,Float>>()
        g.start()
        var x = 0f
        var y = 0f
        for (frame in 0..(Game.DURATION.toInt() + 3) * 60) {
            val o = g.objects.firstOrNull { it.escortThreat && it.targetable && it.hp > it.lockCount + it.enRoute }
                ?: g.objects.firstOrNull { it.targetable && it.hp > it.lockCount + it.enRoute }
            lag.addLast(when {
                g.beamWarning -> g.evadeSide * .9f to .12f
                o != null -> o.nx to o.ny
                else -> 0f to 0f
            })
            if (lag.size > 14) {
                val (tx, ty) = lag.removeFirst()
                x += ((tx - x) * .14f).coerceIn(-.05f, .05f)
                y += ((ty - y) * .14f).coerceIn(-.08f, .08f)
            }
            val held = !automatic && g.time % 1.26f < 1.15f
            g.step(1f / 60, x + .045f * sin(7f * g.time), y + .045f * cos(9f * g.time), held, automatic)
            if (g.phase == WON || g.phase == LOST) break
        }
        assertEquals("failed at ${g.time}", WON, g.phase)
        assertTrue(g.killRate >= 70)
        assertTrue(g.bestChain > 1)
        println("delayed, automatic=$automatic: ${g.grade}, ${g.killRate}%, ${g.hits} hits")
    }

    @Test fun failureAndRetryRestoreTheLatestChapterWithoutFarmingPoints() {
        val g = Game()
        assertFalse(g.canRetry)
        g.start(GameChapter.PASS)
        while (g.time < 162f && !g.menu) g.watch(.033f)
        assertEquals(GameChapter.ABYSS, g.chapter)
        val atEntry = g.score
        repeat(30 * 24) { g.watch(1f / 30) }
        assertTrue(g.score > atEntry)
        var flashed = false
        repeat(30 * 110) {
            g.step(1f / 30, 0f, 0f, false)
            if (g.lastHurt > .9f) flashed = true
        }
        assertTrue(flashed)
        assertEquals(LOST, g.phase)
        assertTrue(g.canRetry)
        g.retry()
        assertFalse(g.canRetry)
        assertEquals(162f, g.time, 0f)
        assertEquals(RESCUE, g.phase)
        assertEquals(atEntry, g.score)
        assertEquals(5, g.hp)
        assertEquals(0, g.lockCount)
        assertEquals(0f, g.lastHurt, 0f)
        assertTrue(g.objects.none { it.kind == BOLT || it.kind == FIREBALL })
    }

    @Test fun chapterSelectionAndRestartDoNotCarryStaleFlightState() {
        val g = Game()
        repeat(20) { g.step(.1f, 0f, 0f, true) }
        assertEquals(TITLE, g.phase)
        for (chapter in GameChapter.entries.reversed()) {
            g.start(chapter)
            assertEquals(chapter.phase, g.phase)
            assertFalse(g.showReport)
            assertEquals(chapter.start, g.time, 0f)
            assertEquals(0, g.score)
            assertTrue(g.objects.count { it.kind == DRAGON } == 1)
            repeat(100) { g.watch(.03f) }
        }
        g.start()
        g.step(.02f, 4f, -3f, false)
        g.step(Float.NaN, 0f, 0f, false)
        g.step(10f, Float.NaN, Float.NEGATIVE_INFINITY, false)
        assertEquals(1f, g.aimX, 0f)
        assertEquals(-1f, g.aimY, 0f)
        assertEquals(.27f, g.time, .0001f)
    }

    @Test fun theSameAdultCrossesTheCloudsAndTheRiderNeverShrinksOnTheEyePass() {
        val g = Game()
        g.start(GameChapter.SONG)
        val cornea = GameObject(-1, WAKE, .1f)
        var adult = -1
        var lastTime = -1f
        var lastX = 0f
        var lastY = 0f
        var lastZ = 0f
        var close = 0
        var passage = 0
        var visibleChin = false
        var passedEye = false
        while (g.time < 677f) {
            g.watch(1f / 72)
            if (g.time < 562.1f) continue
            val w = g.objects.single { it.kind == WHALE && it.slot == 0 }
            val d = g.dragon
            if (adult < 0) adult = w.id
            assertEquals(adult, w.id)
            assertEquals(504f, w.size, .001f)
            assertEquals(2.62f, d.size, .001f)
            assertTrue(w.size / d.size > 190f)
            if (lastTime > 0f) {
                val shift = sqrt((w.x-lastX).pow(2) + (w.y-lastY).pow(2) + (w.z-lastZ).pow(2))
                assertTrue("whale jumped at ${g.time}, ${shift / (g.time-lastTime)} m/s",
                    shift / (g.time-lastTime) < 53f)
            }
            lastTime = g.time
            lastX = w.x
            lastY = w.y
            lastZ = w.z
            cornea.attach(w, GameKun.EYE_X, GameKun.EYE_Y, GameKun.EYE_Z)
            if (g.time in 575f..632f) {
                if (abs(cornea.x) < .55f * -cornea.z && -cornea.z < 115f) visibleChin = true
                if (cornea.x < cornea.z) passedEye = true
                passage++
            }
            if (g.time in 598f..604f) {
                assertTrue(-cornea.z in 16f..22f)
                assertTrue(cornea.x < 0 && cornea.y > 0)
                assertTrue(d.x > 0 && d.y < 0 && d.z - cornea.z > 9f)
                assertTrue("rider scale at ${g.time}", d.size / -d.z in .40f.. .64f)
                for (eye in floatArrayOf(-.032f, .032f)) {
                    val dx = (d.x-eye) / -d.z - (cornea.x-eye) / -cornea.z
                    val dy = d.y / -d.z - cornea.y / -cornea.z
                    assertTrue("rider on pupil at ${g.time}", dx > .30f && dy < -.16f)
                }
                close++
            }
        }
        assertTrue(visibleChin && passedEye && passage > 4000 && close > 420)
    }

    @Test fun answeringLightRetainsItsSightLineOutsideTheCalf() {
        val w = GameObject(-1, WHALE, 17f)
        for (range in floatArrayOf(18f, 36f, 115f)) {
            w.place(-.17f * range, .19f * range, -range)
            val light = GameObject(-2, WAKE, .38f)
            GameKun.call(light, w)
            assertEquals(w.nx, light.nx, 1e-5f)
            assertEquals(w.ny, light.ny, 1e-5f)
            assertEquals(.38f/range, light.size / -light.z, 1e-5f)
            assertTrue(light.z - w.z > .50f * w.size)
        }
    }

    @Test fun firstPassKeepsTheRiderAndTheBrowInTheSameShot() {
        val g = Game()
        val lens = GameObject(-1, WAKE, .1f)
        g.start()
        var seen = 0
        var duration = 0
        var last = Float.POSITIVE_INFINITY
        repeat(27 * 72) {
            g.watch(1f / 72f)
            if (g.harbourPass) {
                duration++
                assertTrue(g.cinematic)
                assertFalse(g.showReport)
                assertEquals(4, g.objects.count { it.kind == SHIP })
                val w = g.objects.single { it.kind == WHALE }
                val d = g.dragon
                assertEquals(GameKun.LENGTH, w.size, 0f)
                assertEquals(GameFlight.DOCK_SIZE, d.size, 0f)
                assertTrue(d.z in -8.8f..-5.5f)
                assertTrue(d.x / -d.z in .32f.. .59f)
                assertTrue(d.y / -d.z in -.3f..-.11f)
                lens.attach(w, GameKun.EYE_X, GameKun.EYE_Y, GameKun.EYE_Z)
                assertTrue(lens.x < last)
                last = lens.x
                if (abs(lens.x / lens.z) < .65f && abs(lens.y / lens.z) < .24f) seen++
            }
        }
        assertTrue(duration in 719..721)
        assertTrue(seen > 220)
        assertTrue(g.speed > 0f && !g.harbourPass)
    }

    @Test fun listeningOnlyCountsEachPhraseOnceAndClearsOnAChapterSeek() {
        val g = Game()
        g.start(GameChapter.HOME)
        repeat(69*24) { g.step(1f / 24f, 1f, -1f, false) }
        assertEquals(5, g.songs)
        assertEquals(0, g.replies)
        assertFalse(g.fought)
        g.start(GameChapter.NIGHT)
        assertEquals(0, g.songs)
        assertEquals(0, g.replies)
    }

    @Test fun calvesKeepTheirOrderWhileEachVoiceHasTimeToAnswer() {
        for (chapter in arrayOf(GameChapter.MIGRATION, GameChapter.HOME)) {
            val g = Game()
            var replies = 0
            g.onCue = { if (it == GameCue.ANSWER) replies++ }
            g.start(chapter)
            val limit = if (chapter == GameChapter.MIGRATION) 779.9f else 2099.9f
            val lanes = arrayOfNulls<GameObject>(9)
            var lastZ = 0f
            var samples = 0
            while (g.time < limit && !g.menu) {
                g.watch(1f / 72f)
                lanes.fill(null)
                for (w in g.objects) if (w.kind == WHALE) lanes[w.slot] = w
                val guide = checkNotNull(lanes[0])
                assertEquals(GameKun.LENGTH, guide.size, .001f)
                if (samples > 0) assertTrue(abs(guide.z-lastZ) < .45f)
                lastZ = guide.z
                var port: GameObject? = null
                for (i in 1..8) {
                    val w = lanes[i] ?: continue
                    if (port != null) {
                        assertTrue("calves cross at ${g.time} in slot $i", w.x-port.x > 9.5f)
                    }
                    assertTrue(w.z < -21f)
                    port = w
                }
                samples++
            }
            assertTrue(samples > 4900)
            assertEquals(if (chapter == GameChapter.MIGRATION) 9 else 5, replies)
            assertEquals(replies, g.songs)
            assertEquals(replies, g.replies)
            if (chapter == GameChapter.HOME) assertTrue(-g.dragon.z in 9f..15f)
        }
    }

    @Test fun reportKeepsTheGiantInFrameAndThePilotBelowTheBlinkingEye() {
        val g = Game()
        g.start(GameChapter.HOME)
        repeat(71 * 24) { g.watch(1f / 24) }
        assertEquals(WON,g.phase)
        val lens = GameObject(-1, WAKE, .1f)
        var closed = 0
        repeat(28 * 24) {
            g.watch(1f / 24)
            val w = g.objects.single { it.kind == WHALE && it.slot == 0 }
            lens.attach(w,GameKun.EYE_X,GameKun.EYE_Y,GameKun.EYE_Z)
            assertEquals(GameKun.LENGTH,w.size,0f)
            assertEquals(2.62f,g.dragon.size,.001f)
            assertTrue(lens.x / -lens.z in .3f.. .45f)
            assertTrue(lens.y / -lens.z in .11f.. .21f)
            assertTrue(g.dragon.y / -g.dragon.z in -.26f..-.21f)
            assertTrue(g.dragon.x / -g.dragon.z in .39f.. .44f)
            val lid = GameKun.blink(g.time, g.phaseTime)
            if (lid == 1f) closed++
            assertTrue(lid in 0f..1f)
        }
        assertTrue(closed in 11..18)
        assertEquals(0f, GameKun.blink(2100f), 0f)
        assertEquals(1f, GameKun.blink(602.75f), 0f)
    }

    @Test fun sunriseEscortAnswersWhaleCallsAndBreaksAwayForTheEndShot() {
        val g = Game()
        var calls = 0
        var replies = 0
        g.onCue = {
            if (it == GameCue.WHALE) calls++
            if (it == GameCue.ANSWER) replies++
        }
        g.start(GameChapter.MIGRATION)
        repeat(129 * 30) { g.watch(1f / 30) }
        assertTrue(calls >= 1 && replies >= 5)
        assertTrue(g.score >= 2500)
        assertTrue(g.cinematic)
        assertTrue(g.dragon.z < -20f)
        assertTrue(g.dragon.y / -g.dragon.z in .30f.. .46f)
        assertTrue(g.dragon.x / -g.dragon.z in -.61f..-.32f)
        assertEquals(8, g.objects.count { it.kind == WHALE })
        g.step(.025f, 0f, 0f, true)
        g.step(.025f, 0f, 0f, false)
        assertTrue(g.objects.none { it.kind == BOLT })
    }

    @Test fun everyChapterCanBeEnteredDirectlyAndContinued() {
        val g = Game()
        for (chapter in GameChapter.entries) {
            val next = GameChapter.entries.getOrNull(chapter.ordinal + 1)
            val until = next?.start ?: Game.DURATION
            g.start(chapter)
            var launched = false
            var beam = false
            var fighters = false
            var core = false
            var wheel = 0f
            for (tick in 0..((until - chapter.start + .5f) * 30).toInt()) {
                if (g.menu || g.chapter != chapter) break
                g.watch(1f / 30)
                beam = beam || g.beamWarning
                assertTrue(g.escortHp in 0..5)
                for (o in g.objects) {
                    if (o.escortThreat) {
                        assertEquals(MISSILE, o.kind)
                        assertTrue(g.escorting)
                        launched = true
                    }
                    if (o.kind == BOLT) fighters = true
                    if (o.kind == CORE && o.targetable) core = true
                    if (o.kind == ECLIPSE) wheel = max(wheel, o.trail)
                    if (o.kind == BEAM) {
                        assertTrue(o.flash in 0f..1f && o.trail in 0f..1f)
                        assertEquals(g.dragon.z, o.z2, .001f)
                    }
                }
            }
            assertEquals(chapter.name, until, g.time, .04f)
            if (next == null) assertEquals(WON, g.phase) else {
                assertEquals(next, g.chapter)
                assertEquals(next.phase, g.phase)
            }
            if (chapter >= GameChapter.MIRROR && chapter < GameChapter.HOME) assertTrue(fighters)
            when (chapter) {
                GameChapter.FROST, GameChapter.ASH -> assertTrue(launched)
                GameChapter.ECLIPSE -> assertTrue(beam && core && wheel > 5f)
                GameChapter.CURRENT -> assertTrue(beam && core)
                GameChapter.ZENITH, GameChapter.MIRROR -> assertTrue(beam)
                GameChapter.HOME -> {
                    assertFalse(fighters)
                    assertFalse(g.fought)
                    assertEquals(5, g.songs)
                    assertEquals(5, g.replies)
                    assertTrue(g.score >= 5 * 500 + 5 * 250)
                }
                else -> Unit
            }
        }
    }

    @Test fun sweepTelegraphsBeforeDamageAndTurningToTheMarkedSideWorks() {
        for (evade in listOf(false, true)) {
            val g = Game()
            g.start(GameChapter.MIRROR)
            var warning = 0f
            var release = 0f
            while (g.chapterTime < 17f) {
                g.step(1f / 60, if (evade) g.evadeSide * .84f else 0f, 0f, false)
                val beam = g.objects.firstOrNull { it.kind == BEAM } ?: continue
                assertTrue(g.beamWarning && g.evadeSide > 0f)
                if (warning == 0f) warning = g.chapterTime
                if (release == 0f && beam.trail > 0f) release = g.chapterTime
                if (release == 0f) assertEquals(5, g.hp)
            }
            assertTrue(release - warning >= 2.9f)
            assertEquals(if (evade) 5 else 4, g.hp)
            assertFalse(g.beamWarning)
        }
    }

    @Test fun losingTheCalfWithHeartsLeftRestoresTheConvoyAndItsCheckpointScore() {
        val g = Game()
        g.start(GameChapter.MIRROR)
        while (g.time < GameChapter.FROST.start && !g.menu) g.watch(1f / 30)
        assertTrue(g.escorting)
        val points = g.score
        assertTrue(points > 0)
        repeat(60 * 30) { g.step(1f / 30, 0f, 0f, false) }
        assertEquals(LOST, g.phase)
        assertEquals(0, g.escortHp)
        assertTrue(g.hp > 0 && g.canRetry)
        g.retry()
        assertEquals(GameChapter.FROST, g.chapter)
        assertEquals(1095f, g.time, .001f)
        assertTrue(g.escorting)
        assertEquals(5, g.escortHp)
        assertEquals(points, g.score)
        assertTrue(g.objects.none { it.escortThreat })
        repeat(60 * 30) { g.watch(1f / 30) }
        assertTrue(g.escorting)
        assertEquals(5, g.escortHp)
        assertTrue(g.score > points)
    }

    @Test fun everyNewCombatChapterCanFailAndRetryWithoutStaleThreats() {
        val g = Game()
        for (chapter in GameChapter.entries.filter { it >= GameChapter.MIRROR && it < GameChapter.HOME }) {
            g.start(chapter)
            repeat(105 * 24) { if (!g.menu) g.step(1f / 24, 0f, 0f, false) }
            assertEquals(chapter.name, LOST, g.phase)
            assertEquals(chapter, g.chapter)
            assertTrue(g.canRetry)
            g.retry()
            assertEquals(chapter.start, g.time, .001f)
            assertEquals(5, g.hp)
            assertEquals(5, g.escortHp)
            assertFalse(g.beamWarning)
            assertTrue(g.objects.none { it.escortThreat || it.kind == BEAM || it.kind == BOLT })
            assertFalse(g.bossActive)
        }
    }

    @Test fun holdingTheCentreWithAssistanceCannotClearAnyCombatChapter() {
        val g = Game()
        for (chapter in GameChapter.entries) {
            if (chapter == GameChapter.NIGHT || chapter == GameChapter.SONG ||
                chapter == GameChapter.MIGRATION || chapter == GameChapter.HOME) continue
            g.start(chapter)
            repeat(150 * 30) { if (!g.menu) g.step(1f / 30, 0f, 0f, false, true) }
            assertEquals(chapter.name, LOST, g.phase)
            assertEquals(chapter, g.chapter)
        }
    }

    @Test fun followingTheWhaleGlintsRewardsEachCallOnceAndKeepsTheSaddleSilent() {
        val g = Game()
        g.start(GameChapter.SONG)
        repeat(89 * 60) { frame ->
            val glint = g.objects.firstOrNull { it.kind == WAKE && it.slot == 3 }
            g.step(1f / 60, glint?.nx ?: 0f, glint?.ny ?: 0f, frame % 5 < 3 && g.listening)
            if (g.listening) assertTrue(g.objects.none { it.kind == BOLT || it.targetable })
        }
        assertEquals(4 * 500, g.score)
        assertEquals(0, g.hits)
    }
}
