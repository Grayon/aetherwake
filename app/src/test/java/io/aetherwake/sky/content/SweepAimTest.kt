package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GameCue
import io.aetherwake.sky.GameKind
import org.junit.Assert.*
import org.junit.Test

class SweepAimTest {
    @Test fun calibratedEyeProjectsEachMarkerThroughTheSamePixel() {
        val sight=SweepAim()
        for (x in listOf(-.28f,0f,.23f)) for (y in listOf(-.09f,.13f)) for (z in listOf(-.16f,0f,.22f)) {
            sight.eye(x,y,z)
            for (a in listOf(-.87f,0f,.72f)) for (b in listOf(-.84f,0f,.82f)) {
                val distance=(SweepAim.DEPTH+z)/(SweepAim.MARK_DEPTH+z)
                val px=x+(a*Game.SLOPE_X*SweepAim.MARK_DEPTH-x)*distance
                val py=y+(b*Game.SLOPE_Y*SweepAim.MARK_DEPTH-y)*distance
                sight.press(.5f+px/SweepAim.WIDTH,.5f-(py-SweepAim.RISE)/SweepAim.HEIGHT)
                sight.sample(.016f,0f,0f,false)
                assertEquals(a,sight.x,.00001f)
                assertEquals(b,sight.y,.00001f)
                assertTrue(sight.firing)
                sight.release()
            }
        }
    }

    @Test fun tapBetweenFramesIsNeverLostAndADragCannotStealAControllerHold() {
        val s=SweepAim()
        s.press(.05f,.82f)
        s.release()
        s.sample(.016f,0f,0f,false)
        assertTrue(s.firing)
        assertEquals(-1f,s.x,0f)
        assertTrue(s.y<0f)
        s.sample(.016f,0f,0f,false)
        assertFalse(s.firing)
        assertTrue(s.x in -.99f..-.80f)
        repeat(12) { s.sample(.016f,.6f,-.1f,false) }
        assertEquals(.6f,s.x,0f)
        s.press(.82f,.4f)
        s.sample(.016f,-.29f,-.34f,true)
        assertTrue(s.firing)
        assertEquals(-.29f,s.x,0f)
        s.move(.79f,.5f)
        s.sample(.016f,.12f,.3f,false)
        assertFalse(s.firing)
        assertEquals(.12f,s.x,0f)
        s.press(.42f,.79f)
        s.reset()
        s.move(.6f,.7f)
        s.sample(.016f,0f,0f,false)
        assertFalse(s.firing)
    }

    @Test fun aPanelSweepOnTheFirstFourDronesFiresOnlyWhenReleased() {
        val s=SweepAim()
        val g=Game()
        val cues=mutableListOf<GameCue>()
        g.start(GameChapter.PASS)
        val dt=1f/60
        fun step() {
            s.sample(dt,0f,0f,false)
            g.step(dt,s.x,s.y,s.firing)
        }
        repeat(480) { step() }
        g.onCue={ cues+=it }
        val targets=g.objects.filter { it.targetable && it.kind==GameKind.DRONE }
        assertEquals(4,targets.size)
        targets.forEachIndexed { i,o ->
            val u=.5f+o.nx*Game.SLOPE_X*SweepAim.DEPTH/SweepAim.WIDTH
            val v=.5f-(o.ny*Game.SLOPE_Y*SweepAim.DEPTH-SweepAim.RISE)/SweepAim.HEIGHT
            assertTrue(u in 0f..1f && v in 0f..1f)
            if(i==0)s.press(u,v) else s.move(u,v)
            repeat(4) { step() }
            assertEquals(i+1,g.lockCount)
        }
        assertEquals(4,cues.count { it==GameCue.LOCK })
        assertTrue(g.objects.none { it.kind==GameKind.BOLT })
        s.release()
        step()
        assertEquals(1,cues.count { it==GameCue.VOLLEY })
        assertTrue(targets.all { it.enRoute==1 })
        // Missiles leave the two wings at 36 ms intervals.
        step()
        assertEquals(1,g.objects.count { it.kind==GameKind.BOLT })
        repeat(6) { step() }
        assertEquals(4,g.objects.count { it.kind==GameKind.BOLT })
        repeat(58) { step() }
        assertEquals(4,cues.count { it==GameCue.BREAK })
    }
}
