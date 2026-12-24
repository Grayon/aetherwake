package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import org.junit.Assert.*
import org.junit.Test

class MeshSubmissionTest {
    @Test fun suppressedAttemptsSkipPackingAndRecoveryUsesTheNewestGeometry() {
        val reports = mutableListOf<Pair<Int, Int>>()
        val upload = MeshUpload { misses, wait -> reports.add(misses to wait) }
        val packed = mutableListOf<Int>()
        var geometry = 0
        fun attempt(accept: Boolean): Boolean {
            geometry++
            return upload.submit {
                packed.add(geometry)
                accept
            }
        }
        for (wait in listOf(2, 4, 8, 16, 32, 60, 60)) {
            assertTrue(upload.ready)
            assertFalse(attempt(false))
            val count = packed.size
            repeat(wait) {
                assertFalse(upload.ready)
                assertFalse(attempt(true))
                assertEquals(count, packed.size)
            }
        }
        assertTrue(attempt(true))
        assertEquals(geometry, packed.last())
        assertEquals(8, packed.size)
        assertEquals(listOf(1 to 2, 7 to 0), reports)
        assertFalse(attempt(false))
        repeat(2) { assertFalse(attempt(true)) }
        assertTrue(attempt(true))
        assertEquals(geometry, packed.last())
    }

    @Test fun skippedWaterAndCloudPackingPreservesVisibilityAndFreshRetryBytes() {
        val g = Game()
        val water = IceContacts()
        val mist = MistFrame()
        val fires = HullFires()
        assertFalse(water.draw(g, pack = false))
        assertFalse(mist.draw(g, 1, .1f, .2f, 0f, fires, pack = false))
        g.start(GameChapter.FROST)
        assertTrue(water.draw(g, pack = false))
        assertTrue(mist.draw(g, 4, .1f, .2f, 0f, fires, pack = false))
        assertTrue(water.data.all { it == 0 })
        assertTrue(mist.data.all { it == 0 })
        g.step(.12f, .2f, .1f, false)
        assertTrue(water.draw(g))
        assertTrue(mist.draw(g, 4, .3f, .4f, 0f, fires))
        assertArrayEquals(IceContacts().also { it.draw(g) }.data, water.data)
        assertArrayEquals(MistFrame().also { it.draw(g, 4, .3f, .4f, 0f, fires) }.data, mist.data)
    }

    @Test fun everyGridCellUsesTheOriginalWindingAndUnsignedIndexRange() {
        for ((cols, rows) in listOf(1 to 1, 2 to 2, 7 to 8, 11 to 5, 15 to 9, 69 to 57, 255 to 257)) {
            val actual = DynamicSurface.grid(cols, rows)
            val reference = ShortArray(6 * (cols - 1) * (rows - 1))
            val used = BooleanArray(cols * rows)
            var n = 0
            for (y in 0 until rows - 1) for (x in 0 until cols - 1) {
                val a = y * cols + x
                for (index in intArrayOf(a, a+1, a+cols+1, a+cols+1, a+cols, a)) {
                    reference[n++] = index.toShort()
                }
            }
            assertEquals(reference.size, n)
            assertArrayEquals(reference, actual)
            for (index in actual) used[index.toInt() and 0xffff] = true
            if (actual.isNotEmpty()) assertTrue(used.all { it })
        }
    }
}
