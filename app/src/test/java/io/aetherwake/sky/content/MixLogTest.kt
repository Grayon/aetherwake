package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import java.io.StringWriter
import org.junit.Assert.*
import org.junit.Test

class MixLogTest {
    @Test fun repeatedAndSkippedExcerptsHaveIndependentTimelines() {
        var ns=1000L
        val text=StringWriter()
        val log=MixLog(text.buffered()) { ++ns }
        val starts=listOf(FlightClip.LOCK,FlightClip.LOCK,FlightClip.SHIP)
        for(clip in starts) {
            val request=FlightPreview(clip,true)
            val g=request.prepare()
            log.level(g,.78f,.1f,0f,0f)
            g.step(1f/60,0f,0f,false)
            log.level(g,.78f,.1f,0f,0f)
            log.finishTake(request.end)
            ns+=100
            log.finishTake()
        }
        val records=text.toString().trim().lines().map { it.split(' ') }
        assertEquals("BMMME".repeat(3),records.joinToString("") { it[0] })
        for((index,rows) in records.chunked(5).withIndex()) {
            val clip=starts[index]
            assertEquals(clip.start.toFloat(),rows.first()[2].toFloat(),.001f)
            assertEquals(clip.end.toFloat(),rows.last()[2].toFloat(),0f)
            assertEquals(rows[3].slice(1..2),rows[4].slice(1..2))
            assertTrue(rows.subList(1,4).zipWithNext().all { (a,b) ->
                a[1].toLong()<b[1].toLong() && a[2].toFloat()<b[2].toFloat()
            })
        }
    }

    @Test fun selectingAChapterEndsTheTakeAtItsLastKnownFrame() {
        var ns=5L
        val out=StringWriter()
        val log=MixLog(out.buffered()) { ++ns }
        val g=Game()
        log.level(g,.78f,.1f,0f,0f)
        log.finishTake()
        g.start(GameChapter.PASS)
        log.level(g,.78f,.1f,0f,0f)
        ns+=200
        log.finishTake()
        log.finishTake()
        g.start(GameChapter.NIGHT)
        log.level(g,.78f,.1f,0f,0f)
        log.finishTake()
        assertEquals(listOf("B 7 45.0","E 7 45.0","B 208 0.0","E 208 0.0"),
            out.toString().lines().filter { it.startsWith("B ") || it.startsWith("E ") })
    }
}
