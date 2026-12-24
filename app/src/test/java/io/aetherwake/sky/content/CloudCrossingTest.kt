package io.aetherwake.sky.content

import io.aetherwake.sky.content.CloudCrossing.Medium
import org.junit.Assert.*
import org.junit.Test

class CloudCrossingTest {
    @Test fun theWhaleCallIsVisibleAndTheSkyCutIsConcealed() {
        assertEquals(0f, CloudCrossing.rising(543.50f), 0f)
        assertEquals(1f, CloudCrossing.rising(546.88f), 0f)
        assertEquals(0f, CloudCrossing.rising(553f), 0f)
        val bank = CloudCrossing()
        for (type in Medium.entries) {
            if (type == Medium.HIT) continue
            bank.update(546.88f, 1f, type)
            assertTrue(bank.color.all { (it ushr 24) == 255 })
            assertTrue(bank.z.all { it in -3.36f..-2.69f })
            assertTrue(bank.x.first() < -5f && bank.y.last() > 5f)
            bank.update(123f, 0f, type)
            assertTrue(bank.color.all { (it ushr 24) == 0 })
        }
    }

    @Test fun densityMovesWithoutDependingOnFrameHistory() {
        val a = CloudCrossing()
        a.update(1199f, .57f, Medium.WATER)
        val before = a.color.clone()
        a.update(1199.31f, .57f, Medium.WATER)
        assertFalse(before.contentEquals(a.color))
        val b = CloudCrossing()
        b.update(1199.31f, .57f, Medium.WATER)
        assertArrayEquals(a.color, b.color)
        a.update(512.3f, .2f, Medium.HIT)
        assertTrue((a.color[CloudCrossing.POINTS/2] ushr 24) < 12)
        assertTrue((a.color.first() ushr 24) > 48)
    }
}
