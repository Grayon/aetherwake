package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class GameRouteTest {
    // GameObject is updated in place, so retaining it would hide a discontinuity.
    private class Pose(o: GameObject) {
        val x = o.x
        val y = o.y
        val z = o.z
        val size = o.size
        val yaw = o.yaw
        val pitch = o.pitch
        val roll = o.roll
    }

    @Test fun memoryCutsNeverRenderBothTheCanyonAndTheReturningPod() {
        val g = Game()
        g.start(GameChapter.MEMORY)
        fun present(kind: GameKind) = g.objects.any { it.kind == kind }
        fun hasTerrain() = present(ICE) || present(ISLAND) || present(ARCH)
        assertEquals("北溟", GameChapter.MEMORY.title)
        assertEquals(780f, g.time, 0f)
        assertTrue(present(ICE) && present(ISLAND))
        assertFalse(present(WHALE))
        // Step with binary-exact 1/64 s increments so exact boundary timestamps are hit
        // and verify terrain and whales never coexist across the entire 08 北溟 frontier.
        repeat(185 * 64 - 1) {
            g.step(1f / 64, g.demoAimX, g.demoAimY, false, true)
            assertFalse("terrain and whale overlapped at ${g.time}s", hasTerrain() && present(WHALE))
        }
        assertFalse(present(WHALE))
        g.step(1f / 64, g.demoAimX, g.demoAimY, false, true)
        assertEquals(965f, g.time, 0f)
        assertTrue(present(WHALE))
        assertFalse(hasTerrain() || present(SHIP))
    }

    @Test fun sharedSceneryAndActorsContinueAcrossSecondActCheckpoints() {
        val g = Game()
        g.start(GameChapter.MIRROR)
        val tracked = setOf(ICE, RUIN, CINDER, WHALE, RAY, ECLIPSE)
        val crossings = mutableSetOf<GameChapter>()
        while (!g.menu) {
            val chapter = g.chapter
            val next = GameChapter.entries.getOrNull(chapter.ordinal + 1)?.start ?: Game.DURATION
            val watch = next - g.time < .05f || g.time in 1303f..1317f
            val before = if (watch) g.objects.filter { it.kind in tracked }.associate { it.id to Pose(it) }
                else emptyMap()
            g.step(1f / 60, g.demoAimX, g.demoAimY, false, true)
            if (!watch || g.menu) continue
            var towers = 0
            for (o in g.objects) {
                val p = before[o.id] ?: continue
                val context = "${o.kind} #${o.slot} at ${g.time} s"
                assertTrue(context, maxOf(abs(o.x - p.x), abs(o.y - p.y), abs(o.z - p.z)) < 1f)
                assertTrue(context, abs(o.size - p.size) < 1f)
                assertTrue(context, maxOf(abs(o.yaw - p.yaw), abs(o.pitch - p.pitch), abs(o.roll - p.roll)) < .03f)
                if (o.kind == RUIN && o.slot < 16) towers++
                if (chapter != g.chapter) crossings += g.chapter
            }
            if (chapter != g.chapter && g.chapter == GameChapter.CITY) assertTrue(towers >= 10)
        }
        assertEquals(GamePhase.WON, g.phase)
        // Only the ice shelf completely disappears before the tide.
        assertEquals(GameChapter.entries.filter { it > GameChapter.MIRROR && it != GameChapter.TIDE }.toSet(),
            crossings)
    }
}
