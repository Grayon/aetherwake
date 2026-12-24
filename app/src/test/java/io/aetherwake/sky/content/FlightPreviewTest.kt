package io.aetherwake.sky.content

import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GameCue
import io.aetherwake.sky.GameKind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FlightPreviewTest {
    @get:Rule val folder=TemporaryFolder()

    private fun request(text:String):FlightPreview? {
        val file=File(folder.root,"preview")
        file.writeText(text)
        val result=FlightPreview.consume(file)
        assertFalse(file.exists())
        assertNull(FlightPreview.consume(file))
        return result
    }

    @Test fun requestsAreOneShotIncludingInvalidOnes() {
        for(text in listOf("","unknown","pilot","ship pilot extra","lock auto","ship\nlock","a".repeat(65)))
            assertNull(text,request(text))
        val sample=checkNotNull(request("  lock\tpilot\r\n"))
        assertTrue(sample.pilot)
        sample.cancel()
        assertFalse(sample.due(67f))
        assertEquals(.12f,sample.delta(68f,.12f),0f)
    }

    @Test fun eachWindowStartsInItsChapterAndPausesOnce() {
        val expected=mapOf(
            "dock" to 0..18, "lock" to 47..67, "impact" to 323..343, "ship" to 480..498,
            "kun" to 590..610, "ice" to 1174..1194, "lava" to 1590..1610, "eclipse" to 2005..2024
        )
        assertEquals(expected.keys.toList(),FlightClip.entries.map { it.key })
        for((name,range) in expected) {
            val sample=checkNotNull(request("$name\n"))
            val game=sample.prepare()
            assertFalse(sample.pilot)
            assertEquals(name,range.first.toFloat(),game.time,.001f)
            assertEquals(name,GameChapter.entries.last { it.start<=game.time },game.chapter)
            val blasts=mutableListOf<GameKind>()
            val cues=mutableListOf<GameCue>()
            game.onCue={ cue ->
                cues.add(cue)
                val kind=game.sounding?.kind
                if(cue==GameCue.BREAK && (kind==GameKind.BOW || kind==GameKind.STERN))blasts.add(kind)
            }
            for(i in 0..1300) {
                val dt=sample.delta(game.time,1f/60)
                game.step(dt,game.demoAimX,game.demoAimY,false,true)
                assertFalse(name,game.menu)
                if(sample.due(game.time))break
            }
            assertEquals(name,range.last.toFloat(),game.time,.001f)
            assertFalse(sample.due(game.time))
            assertEquals(.1f,sample.delta(game.time,.1f),0f)
            if(name=="lock")assertTrue(GameCue.LOCK in cues && GameCue.BREAK in cues)
            if(name=="ship")assertEquals(listOf(GameKind.BOW,GameKind.STERN),blasts)
        }
    }

    @Test fun replayCreatesAnIndependentFlightEvenAfterSwitchingModes() {
        val last=FlightPreview(FlightClip.LOCK,false)
        val demo=last.prepare()
        repeat(20*60) { demo.step(1f/60,demo.demoAimX,demo.demoAimY,false,true) }
        assertTrue(last.due(last.end))
        val repeat=FlightPreview(last.clip,true)
        val pilot=repeat.prepare()
        assertNotSame(demo,pilot)
        assertEquals(47f,pilot.time,.001f)
        assertEquals(0,pilot.score)
        assertEquals(0,pilot.lockCount)
        assertEquals(.05f,repeat.delta(66.95f,.2f),.0001f)
        assertTrue(repeat.due(67f))
        assertFalse(repeat.due(68f))
    }

    @Test fun manualLockStartsBeforeFirstWingAndReleasesRealBolts() {
        val g=checkNotNull(request("lock pilot")).prepare()
        repeat(6*60) { g.step(1f/60,0f,0f,false) }
        val wing=g.objects.filter { it.targetable && it.kind==GameKind.DRONE }
        assertEquals(4,wing.size)
        for(o in wing)repeat(4) { g.step(1f/60,o.nx,o.ny,true) }
        assertEquals(4,g.lockCount)
        g.step(1f/60,0f,0f,false)
        assertEquals(0,g.lockCount)
        assertTrue(wing.all { it.enRoute==1 })
    }

    @Test fun rangeRequestsValidateBoundsAndPrepareArbitraryWindows() {
        for(bad in listOf("range","range 10","range -1 10","range 50 50","range 60 50",
            "range 10 2101","range NaN 20","range 10 20 auto","range 10 20 pilot extra")) {
            assertNull(bad,request(bad))
        }
        val custom=checkNotNull(request("range 48 64\n"))
        assertFalse(custom.pilot)
        assertEquals(48f,custom.start,0f)
        assertEquals(64f,custom.end,0f)
        assertEquals(FlightClip.LOCK,custom.clip)
        val g=custom.prepare()
        assertEquals(48f,g.time,.001f)
        assertEquals(GameChapter.PASS,g.chapter)
        for(i in 0..1100) {
            val dt=custom.delta(g.time,1f/60)
            g.step(dt,g.demoAimX,g.demoAimY,false,true)
            assertFalse(g.menu)
            if(custom.due(g.time))break
        }
        assertEquals(64f,g.time,.001f)

        val piloted=checkNotNull(request("range 1026.5 1038.5 pilot"))
        assertTrue(piloted.pilot)
        assertEquals(1026.5f,piloted.start,0f)
        assertEquals(1038.5f,piloted.end,0f)
    }
}
