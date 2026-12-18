package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameKun
import org.junit.Assert.*
import org.junit.Test

class CreatureFoleyTest {
    @Test fun onlyTheAdultHasAPressureTrack() {
        val game=Game()
        game.start()
        val f=CreatureFoley()
        val events=mutableListOf<CreatureFoley.Passage>()
        while (!game.menu) {
            val before=game.time
            game.step(1f/72,game.demoAimX,game.demoAimY,false,true)
            val cue=f.passage(before,game.time) ?: continue
            assertTrue("Adult missing at ${game.time}",game.objects.any {
                it.kind==GameKind.WHALE && it.size==GameKun.LENGTH && it.slot==0 && it.age>=0f
            })
            assertTrue(cue.pan in -.6f.. .6f && cue.rate in .7f..1.2f && cue.level in .15f.. .64f)
            if (cue.layer==CreatureFoley.Layer.SPRAY) {
                assertTrue("Spray precedes the visible plume at ${cue.at}",GameKun.breath(cue.at) in 0f.. .8f)
            }
            events.add(cue)
        }
        assertEquals(17,events.size)
        assertEquals(CreatureFoley.Layer.entries.toSet(),events.map { it.layer }.toSet())
        assertTrue(events.zipWithNext().all { (a,b)->b.at-a.at>=3f })
        assertTrue(events.any { it.layer==CreatureFoley.Layer.DRAW && it.at in 595f..596f })
        assertTrue(events.any { it.layer==CreatureFoley.Layer.FIN && it.at in 616f..617f })
    }

    @Test fun oneShotBoundariesSurvivePauseSeekAndRestart() {
        val f=CreatureFoley()
        val anchor=616.44f
        val expected=f.passage(anchor-.016f,anchor)
        assertNotNull(expected)
        assertNull(f.passage(anchor,anchor))
        assertNull(f.passage(anchor,anchor+.009f))
        assertNull(f.passage(595f,anchor+.03f))
        assertNull(f.passage(741f,anchor))
        f.reset()
        assertEquals(expected,f.passage(anchor-.18f,anchor+.04f))
        val entries=(0..(2100*24)).mapNotNull { i->f.passage((i-1)/24f,i/24f) }
        for (hz in listOf(30,72,90,120)) {
            val step=hz.toFloat()
            assertEquals(entries,(0..(2100*hz)).mapNotNull { i->f.passage((i-1)/step,i/step) })
        }
    }
}
