package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class TernFlightTest {
    private val stations = arrayOf(
        floatArrayOf(0f,0f,0f), floatArrayOf(-.021f,.010f,-.015f),
        floatArrayOf(-.121f,.024f,-.019f), floatArrayOf(-.243f,.034f,-.033f),
        floatArrayOf(.021f,.010f,-.015f), floatArrayOf(.121f,.024f,-.019f),
        floatArrayOf(.243f,.034f,-.033f), floatArrayOf(0f,.008f,-.058f),
        floatArrayOf(0f,.002f,.074f)
    )

    private fun rig() = Array(TernFlight.JOINTS) { i ->
        if (i == 0) Joint(0f,0f,0f) else {
            val station = stations[(i-1)%9]
            Joint(station[0] + ((i-1)/9-3)*1.53f, station[1], station[2])
        }
    }

    @Test fun articulatedSparsKeepLengthAndFoldAtDifferentTimes() {
        val j = rig()
        var varied = false
        val parents = intArrayOf(0,0,1,2,0,4,5,0,0)
        repeat(432) { n ->
            TernFlight.pose(j,n/72f,.79f)
            assertEquals(0f,j[0].y,0f)
            for (i in 1 until j.size) {
                val p = j[i]
                val k = (i-1)%9
                val norm = p.qx*p.qx+p.qy*p.qy+p.qz*p.qz+p.qw*p.qw
                assertEquals(1f,norm,.00001f)
                if (k == 0) continue
                val root = j[i-k+parents[k]]
                val span = hypot(hypot(p.x-root.x,p.y-root.y),p.z-root.z)
                val rest = hypot(hypot(p.bx-root.bx,p.by-root.by),p.bz-root.bz)
                assertEquals(rest,span,.000002f)
            }
            if (abs(j[4].qz-j[13].qz)>.12f) varied=true
        }
        assertTrue(varied)
    }

    @Test fun seeksAreIndependentOfPriorAnimationAndFrameRate() {
        val j = rig()
        val reference = rig()
        TernFlight.pose(reference,7.3f,.58f)
        repeat(91) { TernFlight.pose(j,it/24f,1f) }
        TernFlight.pose(j,7.3f,.58f)
        for (i in j.indices) {
            val a=j[i]
            val b=reference[i]
            assertEquals(a.x,b.x,0f)
            assertEquals(a.y,b.y,0f)
            assertEquals(a.z,b.z,0f)
            assertEquals(a.qw,b.qw,0f)
            assertEquals(a.sx,b.sx,0f)
        }
    }
}
