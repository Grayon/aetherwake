package io.aetherwake.sky.content

import io.aetherwake.sky.*
import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test

class HullFiresTest {
    @Test fun smokeTracksRealDamageAndVacatedSlotsBecomeEmpty() {
        val game = Game()
        game.start(GameChapter.ARMADA)
        val fires = HullFires()
        val mist = MistFrame()
        fun sample() {
            val ship = game.objects.single { it.kind == SHIP && it.slot == 0 }
            fires.update(game, ship, null, null)
        }
        fun draw() {
            assertTrue(mist.draw(game, 2, -.46f, .39f, 0f, fires))
        }
        sample()
        val guns = game.objects.filter { it.kind == TURRET }
        assertTrue(guns.isNotEmpty())
        for (gun in guns) repeat(gun.hp) { game.hit(gun) }
        repeat(8) {
            game.step(.1f, 0f, 0f, false)
            sample()
        }
        assertTrue(fires.power > 0f)
        draw()
        val burning = mist.data.clone()
        assertTrue(fires.fore.flux + fires.aft.flux > 1000f)
        fires.reset()
        draw()
        val empty = mist.data.clone()
        assertEquals(0f, fires.fore.flux + fires.aft.flux, 0f)
        // Same timestamp, horizon and aim. Every changed patch is a
        // former smoke slot, including its packed RGBA and both UVs.
        var opaque = 0
        for (i in empty.indices) if (burning[i] != empty[i]) {
            assertEquals("live data at $i", 0, empty[i])
            if (i % 6 == 3 && (burning[i] ushr 24) > 0) opaque++
        }
        assertTrue("visible smoke", opaque > 0)
        val strips = (4 until burning.size step 6).filter { burning[it] != empty[it] }
            .map { (Float.fromBits(burning[it]) * 8).toInt() }
        assertTrue(strips.all { it in 4..7 })
        assertTrue(strips.any { it == 7 } && strips.any { it != 7 })
        assertArrayEquals(MistFrame().also {
            it.draw(game, 2, -.46f, .39f, 0f, fires)
        }.data, empty)
    }

    @Test fun volcanicPlumesAndWhaleSprayReuseInactiveExhaustWithoutResidue() {
        val g=Game()
        val frame=MistFrame()
        val fires=HullFires()
        val start=(6+14)*11*5*6
        val end=start+24*11*5*6
        fun inspect(sky:Int,from:Int):Int {
            assertTrue(frame.draw(g,sky,-.54f,.21f,.19f,fires))
            var pixels=0
            for(i in from until end step 6) {
                if((frame.data[i+3] ushr 24)==0)continue
                for(k in 0..2)assertTrue(Float.fromBits(frame.data[i+k]).isFinite())
                assertTrue(Float.fromBits(frame.data[i+2])< -3f)
                for(k in 4..5)assertTrue(Float.fromBits(frame.data[i+k]) in 0f..1f)
                pixels++
            }
            return pixels
        }
        fun at(time:Float) {
            while(g.time<time && !g.menu)g.step(1f/30f,g.demoAimX,g.demoAimY,false,true)
            assertEquals(time,g.time,.07f)
        }
        g.start(GameChapter.CALDERA)
        at(1575f)
        assertTrue(inspect(6,start)>85)
        assertEquals(0,inspect(7,start))
        g.start(GameChapter.FURNACE)
        at(489.7f)
        assertTrue(inspect(2,start+16*11*5*6)>40)
        at(493f)
        assertEquals(0,inspect(2,start))
    }

    @Test fun everyChapterFitsTheSharedAtmosphereMesh() {
        val game = Game()
        val fires = HullFires()
        val mist = MistFrame()
        val vertices = mist.data.size / 6
        val indices = mist.indices().map { it.toInt() and 65535 }
        assertTrue(indices.all { it < vertices })
        assertEquals(vertices, indices.toSet().size)
        var draws = 0
        for (chapter in GameChapter.entries) {
            game.start(chapter)
            repeat(41) { game.step(.1f, 0f, 0f, false) }
            for (sky in 0..8) {
                if (!mist.draw(game, sky, -.46f, .39f, 1f, fires)) continue
                draws++
                for (j in mist.data.indices step 6) {
                    for (k in 0..2) assertTrue(Float.fromBits(mist.data[j+k]).isFinite())
                    assertTrue(Float.fromBits(mist.data[j+2]) <= 0f)
                    for (k in 4..5) assertTrue(Float.fromBits(mist.data[j+k]) in 0f..1f)
                }
            }
        }
        assertTrue(draws >= GameChapter.entries.size)
    }

    @Test fun onlyFatalHitsLeaveAttachedDamageAndRestartClearsIt() {
        val game = Game()
        game.start(GameChapter.ARMADA)
        val fires = HullFires()
        fun ship() = game.objects.single { it.kind == SHIP && it.slot == 0 }
        fun sample() = fires.update(game, ship(), null, null)
        val gun = game.objects.first { it.kind == TURRET }
        sample()
        val breach = fires.breaches.single { it.mount === gun }
        game.blast(gun, 7f)
        game.hit(gun)
        game.step(.1f, 0f, 0f, false)
        sample()
        assertTrue(gun.hp > 0 && breach.start < 0f)

        repeat(gun.hp) { game.hit(gun) }
        game.step(.1f, 0f, 0f, false)
        assertFalse(gun in game.objects)
        sample()
        assertEquals(1, fires.breaches.count { it.start >= 0f })
        val u = breach.u
        val v = breach.v
        val w = breach.w
        val x = breach.x
        val expected = GameObject(-1, TURRET, gun.size)
        repeat(3) {
            game.step(.2f, 0f, 0f, false)
            sample()
            expected.attach(ship(), u, v, w)
            assertEquals(expected.x, breach.x, 1e-4f)
            assertEquals(expected.y, breach.y, 1e-4f)
            assertEquals(expected.z, breach.z, 1e-4f)
        }
        assertNotEquals(x, breach.x, 1e-3f)
        assertTrue(fires.power > 0f)

        game.start(GameChapter.ARMADA)
        sample()
        assertEquals(0f, fires.power, 0f)
        assertTrue(fires.breaches.none { it.start >= 0f || it.mount === gun })
        fires.reset()
        assertEquals(0, fires.count)
    }
}
