package io.aetherwake.sky.content

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class StormDischargeTest {
    @Test fun resumingAndEchoFollowTheSameChannel() {
        val mesh = StormDischarge()
        val shapes = mutableSetOf<Int>()
        for (id in 16..99) {
            val t = id * 9.63f - 1.35f
            assertFalse(mesh.update(t, 0f, .19f, 0f, 0f))
            mesh.update(t + .045f, .045f, .55f, 0f, 0f)
            val leader = mesh.blue.copyOf()
            val x = mesh.x.copyOf()
            assertTrue(shapes.add(x.contentHashCode()))
            mesh.update(t + .115f, .115f, 1f, 0f, 0f)
            val peak = mesh.blue.copyOf()
            assertTrue(peak.sum() > 4f * leader.sum())
            assertTrue(x.contentEquals(mesh.x))
            mesh.update(t + .59f, .59f, .38f, 0f, 0f)
            assertTrue(x.contentEquals(mesh.x))
            assertTrue(peak.indices.all { mesh.blue[it] <= peak[it] * .381f })
            mesh.update(t + 9.74f, .11f, 1f, 0f, 0f)
            mesh.update(t + .115f, .115f, 1f, 0f, 0f)
            assertTrue(x.contentEquals(mesh.x))
            assertTrue(peak.contentEquals(mesh.blue))
        }
    }

    @Test fun stagedPathsMatchDirectChapterEntry() {
        val mesh = StormDischarge()
        val direct = StormDischarge()
        for (id in 16..99) {
            val t = id * 9.63f - 1.35f
            val frames = if (id % 2 == 0) 38 else 8
            for (i in 39 downTo 40 - frames) {
                val dt = i / 72f
                assertFalse(mesh.update(t - dt, 9.63f - dt, 0f, 0f, 0f, true))
            }
            direct.update(t + .11f, .11f, 1f, 0f, 0f)
            mesh.update(t + .11f, .11f, 1f, 0f, 0f)
            assertTrue(direct.x.contentEquals(mesh.x))
            assertTrue(direct.y.contentEquals(mesh.y))
            assertTrue(direct.z.contentEquals(mesh.z))
            assertTrue(direct.blue.contentEquals(mesh.blue))
        }
    }

    @Test fun stereoAndBrightnessBudget() {
        val mesh = StormDischarge()
        assertTrue(mesh.x.size < 7000)
        assertTrue(mesh.indices.size < 36000)
        assertTrue(mesh.indices.all { it.toInt() in mesh.x.indices })
        // Compare against just the old 16-sided additive sky glow (exclude
        // the old GLB). Integrate projected triangle area times mean radiance.
        val area = 8 * sin(PI / 8) * (54.0 / 81).pow(2)
        val oldBlue = area * (.72 * .22 * .22 + .17 * 1.22) / 3
        for (id in 16..99) {
            mesh.update(id * 9.63f - 1.24f, .11f, 1f, 0f, 0f)
            for (i in mesh.x.indices) {
                assertTrue(abs(mesh.x[i]) < 240f && abs(mesh.y[i]) < 240f)
                assertTrue(-mesh.z[i] in 60f..130f) // 64 mm IPD gives < .062 degrees
                assertTrue(mesh.blue[i] in 0f..1f)
            }
            for (eye in floatArrayOf(-.032f, .032f)) {
                fun x(i: Int) = (mesh.x[i] - eye) / -mesh.z[i]
                fun y(i: Int) = mesh.y[i] / -mesh.z[i]
                var blue = 0.0
                for (i in mesh.indices.indices step 3) {
                    val a = mesh.indices[i].toInt()
                    val b = mesh.indices[i+1].toInt()
                    val c = mesh.indices[i+2].toInt()
                    val det = (x(b) - x(a)) * (y(c) - y(a)) - (x(c) - x(a)) * (y(b) - y(a))
                    blue += abs(det) * (mesh.blue[a] + mesh.blue[b] + mesh.blue[c]) / 6
                }
                assertTrue("Storm $id blue $blue vs $oldBlue", blue < oldBlue)
            }
        }
    }

    @Test fun reticleSuppressesNearbyFilaments() {
        val mesh = StormDischarge()
        for (id in 16..99) {
            val t = id * 9.63f - 1.24f
            mesh.update(t, .11f, 1f, 0f, 0f)
            val target = mesh.x.indices.filter {
                abs(mesh.x[it] / mesh.z[it]) <= .445f && abs(mesh.y[it] / mesh.z[it]) <= .267f
            }.maxByOrNull { mesh.blue[it] } ?: continue
            val u = mesh.x[target] / -mesh.z[target]
            val v = mesh.y[target] / -mesh.z[target]
            mesh.update(t, .11f, 1f, u, v)
            for (i in mesh.x.indices) {
                val dx = mesh.x[i] / -mesh.z[i] - u
                val dy = mesh.y[i] / -mesh.z[i] - v
                if (dx*dx + dy*dy < .0025f) assertEquals(0f, mesh.blue[i], 0f)
            }
        }
    }
}
