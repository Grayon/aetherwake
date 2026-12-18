package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import org.junit.Assert.*
import org.junit.Test

class IceContactsTest {
    @Test fun routeChangesClearTheDrawAndReentryRestoresTheSameMesh() {
        val g = Game()
        val mesh = IceContacts()
        assertFalse(mesh.draw(g))
        g.start(GameChapter.FROST)
        assertTrue(mesh.draw(g))
        val first = mesh.data.copyOf()
        g.start(GameChapter.TIDE)
        assertFalse(mesh.draw(g))
        g.start(GameChapter.FROST)
        assertTrue(mesh.draw(g))
        assertArrayEquals(first, mesh.data)
    }

    @Test fun diveStaysBehindTheReticleWithFiniteTextureCoordinates() {
        val g = Game()
        val mesh = IceContacts()
        g.start(GameChapter.MIRROR)
        repeat(60) { g.step(.25f, g.demoAimX, g.demoAimY, false, true) }
        assertEquals(1012f, g.time, .001f)
        assertTrue(mesh.draw(g))
        val data = mesh.data
        assertTrue(mesh.indices().all { it.toInt() in 0 until data.size / 6 })
        var ice = false
        var wake = false
        for (i in data.indices step 6) {
            val alpha = data[i + 3] ushr 24
            if (alpha == 0) continue
            assertTrue(alpha < 255)
            val x = Float.fromBits(data[i])
            val y = Float.fromBits(data[i + 1])
            val z = Float.fromBits(data[i + 2])
            assertTrue(x in -330f..330f && y in -330f..0f && z in -330f..-6f)
            val u = Float.fromBits(data[i + 4])
            val v = Float.fromBits(data[i + 5])
            assertTrue(u in 0f..1f && v in 0f..1f)
            if (u < .75f) ice = true else wake = true
        }
        assertTrue(ice && wake)
    }
}
