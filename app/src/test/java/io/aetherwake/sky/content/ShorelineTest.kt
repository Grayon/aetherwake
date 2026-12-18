package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameMagma
import org.junit.Assert.*
import org.junit.Test

class ShorelineTest {
    @Test fun bothRockRowsStayInTheLakeDuringTheDiveAndExit() {
        val g = Game()
        g.start(GameChapter.CALDERA)
        val slots = mutableSetOf<Int>()
        var descending = false
        repeat(864) {
            g.step(.25f, g.demoAimX, g.demoAimY, false, true)
            for (o in g.objects) {
                if (o.kind != GameKind.CINDER || o.age < 0f) continue
                val m = GameMagma.slope(o.x, -o.z, g.time, g.dive)
                val waterline = -GameMagma.clearance(g.dive) + o.z * m
                val height = (o.y - waterline) / (.5f * o.size)
                assertTrue("slot ${o.slot} at ${g.time}s, y/r $height", height in -.036f.. .183f)
                slots.add(o.slot)
                if (g.dive > .98f) descending = true
            }
        }
        assertTrue(descending)
        assertEquals((0..11).toSet() + (16..19), slots)
    }

    @Test fun theEyeMovesTheSunlightWithoutMovingTheShore() {
        val g = Game()
        val mesh = IceContacts()
        for (chapter in listOf(GameChapter.MIRROR, GameChapter.CALDERA)) {
            g.start(chapter)
            val target = if (chapter == GameChapter.MIRROR) 1012f else 1627f
            while (g.time < target) g.step(.25f, g.demoAimX, g.demoAimY, false, true)
            assertTrue(mesh.draw(g, -.36f, .08f, -.04f))
            val left = mesh.data.copyOf()
            assertTrue(mesh.draw(g, .36f, .08f, -.04f))
            var change = 0
            var contacts = 0
            for (i in left.indices step 6) {
                val a = mesh.data[i+3] ushr 24
                if (a == 0 && left[i+3] ushr 24 == 0) continue
                for (k in 0..5) if (k != 3) assertEquals(left[i+k], mesh.data[i+k])
                val u = Float.fromBits(left[i+4])
                val v = Float.fromBits(left[i+5])
                assertTrue(u in 0f..1f && v in 0f..1f)
                val z = Float.fromBits(left[i+2])
                assertTrue(z in -330f..-6f)
                if (u >= .875f) {
                    if (left[i+3] != mesh.data[i+3]) change++
                } else {
                    if (chapter == GameChapter.CALDERA) assertTrue(u >= .5f)
                    else assertTrue(u < .5f)
                    contacts++
                }
            }
            assertTrue(change > 4)
            assertTrue(contacts > 0)
        }
    }
}
