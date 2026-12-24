package io.aetherwake.sky

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class FlightParityTest {
    private fun same(expected: Float, actual: Float) =
        assertEquals(expected.toRawBits(), actual.toRawBits())

    @Test fun attachmentAndTurretSwivelKeepTheOriginalFloatOrder() {
        val parent = GameObject(1, GameKind.SHIP, 79f)
        val gun = GameObject(2, GameKind.TURRET, 3.1f)
        for (i in -100..100) {
            parent.place(.31f * i, -.5f * i, -49f + .13f * i)
            parent.yaw = i * .078f
            parent.pitch = i * -.023f
            parent.roll = i * .037f
            val u = if (i % 2 == 0) -.178f else .143f
            val v = -.016f
            val w = i * .00635f
            val r = parent.size * .5f
            val a = u * cos(parent.roll) - v * sin(parent.roll)
            val b = u * sin(parent.roll) + v * cos(parent.roll)
            val h = b * cos(parent.pitch) - w * sin(parent.pitch)
            val c = b * sin(parent.pitch) + w * cos(parent.pitch)
            val x = parent.x + r * (a * cos(parent.yaw) + c * sin(parent.yaw))
            val y = parent.y + r * h
            val z = parent.z + r * (c * cos(parent.yaw) - a * sin(parent.yaw))
            gun.attach(parent, u, v, w)
            same(x, gun.x)
            same(y, gun.y)
            same(z, gun.z)
            same(atan2(-x, -z), gun.yaw)
            same(atan2(y, hypot(x, z)), gun.pitch)
        }
    }

    @Test fun allLanesMatchPerCalfEvaluationAcrossChapterSeeks() {
        val g = Game()
        // Interleave repeated seeks so a stale per-flight or global offset is visible.
        for (chapter in listOf(GameChapter.MIGRATION, GameChapter.HOME, GameChapter.MIGRATION)) {
            g.start(chapter)
            val home = chapter == GameChapter.HOME
            val samples = if (home) listOf(0f, 5.5f, 6f, 29f, 46.5f, 60f)
                else listOf(11f, 26f, 52.5f, 121f, 135f, 159f)
            for (s in samples) {
                val time = if (home) 2030f + s else 610f + s
                while (!g.menu && g.time < time) g.step(.125f, g.demoAimX, g.demoAimY, false, true)
                same(time, g.time)
                val calves = g.objects.filter { it.kind == GameKind.WHALE && it.slot > 0 }
                assertTrue(calves.isNotEmpty())
                for (calf in calves) {
                    val i = calf.slot - 1
                    if (home) {
                        val spacing = 13.58f + 1.28f*ramp(s, 32f, 51f) + 3.06f*ramp(s, 49f, 70f)
                        val x = (i-3.5f)*spacing + GamePod.meridian(s) + 1.35f*sin(.262f*s + 2.45f*i)
                        same(when {
                            i == 0 && s < 6f -> -69f + (x + 69f)*ramp(s, 0f, 6f)
                            i == 7 -> x + 2.38f
                            else -> x
                        }, calf.x)
                    } else {
                        val entry = 11f + i*3.35f
                        val flight = s*(.251f + .011f*i) + 2.38f*i
                        val spread = 12.63f + 1.21f*ramp(s, 107f, 120f) +
                            1.08f*ramp(s, 121f, 135f) + 1.83f*ramp(s, 132f, 163f)
                        val vx = (GamePod.river(s + .1f) - GamePod.river(s - .1f))*5f
                        same((i-3)*spread + GamePod.river(s) + 1.01f*sin(.71f*flight) -
                            (1f-ramp(s, entry, entry+6.36f))*1.86f, calf.x)
                        same(-.031f*vx + .126f*sin(flight) + .041f*(i-3), calf.yaw)
                        same(.186f*sin(.7f*flight) - .018f*vx, calf.roll)
                    }
                }
            }
        }
    }

    @Test fun countdownAndBatteryTextReuseOnlyMatchingDisplayedValues() {
        val text = ObjectiveText()
        val guns = text.progress("右舷炮台", 2, 10)
        assertEquals("右舷炮台 · 2 / 10", guns)
        assertSame(guns, text.progress("右舷炮台", 2, 10))
        assertEquals("右舷炮台 · 2 / 7", text.progress("右舷炮台", 2, 7))
        assertEquals("左舷炮台 · 2 / 7", text.progress("左舷炮台", 2, 7))
        assertEquals("左舷炮台 · 3 / 7", text.progress("左舷炮台", 3, 7))
        val lid = text.countdown("击破炉盖", 9)
        assertSame(lid, text.countdown("击破炉盖", 9))
        assertEquals("摧毁熔炉核心 · 9s", text.countdown("摧毁熔炉核心", 9))
        assertEquals("焚尽日心 · 9s", text.countdown("焚尽日心", 9))
        assertEquals("焚尽日心 · 8s", text.countdown("焚尽日心", 8))
    }

    @Test fun bothActsReuseInstructionsUntilTheDisplayedTextChanges() {
        val g = Game()
        for (chapter in listOf(GameChapter.ARMADA, GameChapter.CURRENT, GameChapter.ZENITH, GameChapter.ECLIPSE)) {
            g.start(chapter)
            val stop = GameChapter.entries[chapter.ordinal+1].start
            var previous = ""
            var repeats = 0
            while (!g.menu && g.time < stop) {
                g.step(1f/72, g.demoAimX, g.demoAimY, false, true)
                val current = g.instruction
                if (current == previous && (current.endsWith("s") || current.startsWith("天锁 ") ||
                        current.startsWith("右舷炮台") || current.startsWith("摧毁舰炮"))) {
                    assertSame(current, previous, current)
                    repeats++
                }
                previous = current
            }
            assertTrue("no repeated live objective in $chapter", repeats > 0)
        }
    }
}
