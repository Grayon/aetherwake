package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class FlightScoreRecoveryTest {
    private class Decoder:ScoreWorker {
        var attempts=0
        var closes=0
        var failures=0
        var prefix=0
        var broken=true
        var defer=false
        var accept=true
        val jobs=ArrayDeque<()->Unit>()
        val publishers=mutableListOf<(Int)->Boolean>()

        override fun post(task:()->Unit):Boolean {
            if(!accept)return false
            if(defer)jobs.addLast(task) else task()
            return true
        }

        override fun decode(resource:Int,data:ShortArray,publish:(Int)->Boolean):Int {
            attempts++
            publishers.add(publish)
            if(broken) {
                if(prefix>0)assertTrue(publish(prefix))
                throw IOException("interrupted data")
            }
            data.fill(8192)
            assertTrue(publish(data.size/2))
            return data.size/2
        }

        override fun now()=1L
        override fun report(message:String,error:Exception?) { if(error!=null)failures++ }
        override fun close() { closes++ }
    }

    // A one-second section plus the real release tail keeps each fixture small.
    private val decoder=Decoder()
    private val score=FlightScore(intArrayOf(1,2),floatArrayOf(0f,1f),decoder)
    private fun update()=score.update(0f,0,1f,1f,true,false,null)
    private fun audible():Boolean {
        val out=FloatArray(960)
        score.render(out,480,10L)
        return out.any { it!=0f }
    }

    @Test fun restartReplacesADeadSourceBeforeItsFirstPrefix() = recover(0)
    @Test fun restartReplacesAPartiallyPublishedSource() = recover(4800)

    private fun recover(prefix:Int) {
        decoder.prefix=prefix
        update()
        val stale=decoder.publishers.single()
        repeat(20) { update() }
        assertEquals(1,decoder.attempts)
        assertFalse(audible())
        decoder.broken=false
        score.restart()
        update()
        assertEquals(2,decoder.attempts)
        assertFalse(stale(48000))
        assertTrue(audible())
        score.restart()
        update()
        assertEquals(2,decoder.attempts)
        assertTrue(audible())
        score.close()
        assertFalse(audible())
        assertFalse(decoder.publishers.last()(24000))
    }

    @Test fun noPerFrameRetryStormOrPostCloseDecode() {
        repeat(3) { generation ->
            score.restart()
            repeat(100) { update() }
            assertEquals(generation+1,decoder.attempts)
            assertEquals(decoder.attempts,decoder.failures)
        }
        score.close()
        score.close()
        score.restart()
        update()
        assertEquals(1,decoder.closes)
        assertEquals(3,decoder.attempts)
    }

    @Test fun lateFailureOfAReusedProducerIsRetriedOnceInTheNewGeneration() {
        decoder.defer=true
        update()
        score.restart()
        update()
        assertEquals(1,decoder.jobs.size)
        decoder.jobs.removeFirst()()
        decoder.broken=false
        repeat(5) { update() }
        assertEquals(1,decoder.jobs.size)
        decoder.jobs.removeFirst()()
        assertTrue(audible())
        assertEquals(2,decoder.attempts)
    }

    @Test fun rejectedPostsRemainBoundedAndRetiredJobsCannotPublish() {
        decoder.accept=false
        repeat(5) { update() }
        assertEquals(1,decoder.failures)
        decoder.accept=true
        decoder.defer=true
        score.restart()
        update()
        score.close()
        decoder.jobs.removeFirst()()
        assertEquals(0,decoder.attempts)
    }
}
