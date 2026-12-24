package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test

class TernPassageTest {
    @Test fun sixPassagesNeverCrossAnActiveFightOrTheReticle() {
        val game = Game()
        val pass = TernPassage()
        assertFalse(pass.update(game))
        game.start()
        val entries = mutableListOf<Float>()
        var present = false
        var previousZ = 0f
        while (!game.menu) {
            game.step(1f/30f,game.demoAimX,game.demoAimY,false,true)
            val active = pass.update(game)
            if (active) {
                if (!present) entries.add(game.time)
                else assertTrue(pass.z < previousZ)
                previousZ = pass.z
                assertFalse(game.listening || game.showReport || game.locked || game.beamWarning)
                assertTrue(pass.z < -13f && pass.y > -.24f*pass.z)
                assertTrue(pass.gust in 0f..1f)
                for (o in game.objects) if (o.age >= 0f) {
                    assertFalse(o.targetable)
                    assertFalse(o.kind == BOLT || o.kind == FIREBALL || o.kind == BURST ||
                        o.kind == BEAM || o.kind == MISSILE)
                }
            }
            present=active
        }
        assertFalse(pass.update(game))
        assertEquals(entries.toString(),6,entries.size)
        val cuts=floatArrayOf(14.7f,94.28f,484.04f,580.33f,742.18f,2082.3f)
        for(i in cuts.indices)assertEquals(cuts[i],entries[i],.04f)
    }
}
