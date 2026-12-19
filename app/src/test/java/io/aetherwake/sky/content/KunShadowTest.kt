package io.aetherwake.sky.content

import io.aetherwake.sky.*
import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test

class KunShadowTest {
    @Test fun theShadowFollowsTheSunAndTheBodyInMetres() {
        val w = GameObject(-1, WHALE, GameKun.LENGTH)
        val d = GameObject(-2, DRAGON, 2.62f)
        val shade = KunShadow()
        GameKun.broadside(w, 0f, 0f, 56f, 0f)
        d.place(.7f, -.4f, -6.2f)
        assertEquals(1f, shade.amount(w,d,0f,0f,-1f), .001f)
        assertEquals(0f, shade.amount(w,d,0f,0f,1f), .001f)
        assertEquals(0f, shade.amount(w,d,0f,1f,-.1f), .001f)
        var partial = false
        var prior = 1f
        for (i in 1..100) {
            val shadow = shade.amount(w,d,0f,i*.01f,-1f)
            assertTrue(shadow <= prior + .001f)
            if (shadow in .08f.. .92f) partial = true
            prior = shadow
        }
        assertTrue(partial)
        assertEquals(0f, prior, .001f)
    }

    @Test fun twoSeparateJetsArcInTheSlipstreamAndCanBeRewound() {
        val w = GameObject(-1, WHALE, GameKun.LENGTH)
        GameKun.broadside(w, 0f, 0f, 93f, 0f)
        val spray = KunSpray()
        spray.set(w)
        var falling = 0
        var rising = 0
        var peak = 0f
        val crown = w.y + KunSpray.HEIGHT * GameKun.RADIUS
        for (i in 0 until KunSpray.COUNT) {
            assertFalse(spray.sample(i, 0f))
            assertTrue(spray.sample(i, 1.6f))
            assertTrue(spray.radius in .01f.. .25f && spray.glint in 0f..1.2f)
            val x = spray.x
            val y = spray.y
            val z = spray.z
            if (spray.vy>0f) rising++
            peak = maxOf(peak, y-crown)
            val vy = spray.vy
            assertTrue(spray.sample(i,1.601f))
            assertEquals(vy,(spray.y-y)*1000f,.06f)
            for (j in 1..8) {
                if (!spray.sample(i, 1.6f + j*.25f)) break
                if (spray.vy<0f) { falling++; break }
            }
            assertFalse(spray.sample(i,4.8f))
            assertTrue(spray.sample(i,1.6f))
            assertEquals(x,spray.x,0f)
            assertEquals(y,spray.y,0f)
            assertEquals(z,spray.z,0f)
        }
        assertTrue(rising>140 && falling>160)
        assertTrue(peak in 35f..60f)

        w.place(0f,0f,-122f)
        w.yaw = 0f
        spray.set(w)
        for (i in 0 until KunSpray.COUNT) {
            var emerged = false
            for (tick in 0..130) if (spray.sample(i,tick/72f)) {
                val sign = if (i%2==0) 1f else -1f
                assertEquals(sign*GameKun.RADIUS*KunSpray.LATERAL,spray.x,.42f)
                assertEquals(GameKun.RADIUS*KunSpray.HEIGHT,spray.y,1f)
                emerged = true
                break
            }
            assertTrue(emerged)
        }
    }

    @Test fun vapourLeavesTheBrowThenReleasesTheSameSmokeMesh() {
        val f = MistFrame()
        val g = Game()
        val fires = HullFires()
        g.start(GameChapter.SONG)
        val start = (6+14+12)*11*5*6
        val end = start+12*11*5*6
        fun count(t: Float): Int {
            while (g.time < t && !g.menu) g.step(1f/72,g.demoAimX,g.demoAimY,false,true)
            assertTrue(f.draw(g,3,.13f,.12f,0f,fires))
            var count = 0
            for (i in start until end step 6) {
                if ((f.data[i+3] ushr 24)==0) continue
                for (j in 0..2) assertTrue(Float.fromBits(f.data[i+j]).isFinite())
                assertTrue(Float.fromBits(f.data[i+2]) < -4f)
                for (j in 4..5) assertTrue(Float.fromBits(f.data[i+j]) in 0f..1f)
                count++
            }
            return count
        }
        assertEquals(0,count(572f))
        assertTrue(count(574.1f)>200)
        assertEquals(0,count(580f))
        assertTrue(count(583.9f)>180)
        assertEquals(0,count(589f))
        val again = MistFrame()
        assertTrue(again.draw(g,3,.13f,.12f,0f,fires))
        assertArrayEquals(again.data,f.data)
    }
}
