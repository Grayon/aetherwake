package io.aetherwake.sky.content

import io.aetherwake.sky.content.AudioOutput.Change.NONE
import io.aetherwake.sky.content.AudioOutput.Change.PAUSE
import io.aetherwake.sky.content.AudioOutput.Change.WAKE
import org.junit.Assert.*
import org.junit.Test

class AudioRecoveryTest {
    @Test fun resumedFlightWaitsForTrackingAndDeliberateContinue() {
        val output=AudioOutput()
        output.resume()
        assertEquals(WAKE,output.mix(paused=false,muted=false))
        assertEquals(PAUSE,output.suspendAll())
        assertFalse(output.active)
        assertEquals(NONE,output.mix(false,false))
        output.resume()
        assertTrue(output.active)
        // No pose means no mix during the grace period. Later mixes are paused.
        repeat(5) { assertEquals(NONE,output.mix(true,false)) }
        assertEquals(WAKE,output.mix(false,false))
        assertEquals(NONE,output.mix(false,false))
        assertEquals(PAUSE,output.mix(true,false))
        assertEquals(NONE,output.suspendAll())
    }

    @Test fun mutedLaunchAndUnchangedTitleReconcileOncePerWake() {
        val output=AudioOutput()
        output.resume()
        assertEquals(NONE,output.mix(false,true))
        repeat(3) {
            assertEquals(NONE,output.suspendAll())
            output.resume()
        }
        assertEquals(WAKE,output.mix(false,false))
        assertEquals(PAUSE,output.suspendAll())
        output.resume()
        assertEquals(WAKE,output.mix(false,false))
        assertEquals(PAUSE,output.mix(false,true))
        assertEquals(NONE,output.mix(false,true))
    }

    @Test fun separatedTrackDeathsDoNotExhaustTheRetryBudget() {
        val writer=WriterRecovery()
        repeat(8) {
            repeat(150) { writer.healthyBlock() }
            assertEquals(25L,writer.outputFailure())
            assertFalse(writer.unavailable)
        }
        assertEquals(50L,writer.outputFailure())
        writer.healthyBlock()
        assertEquals(25L,writer.outputFailure())
    }

    @Test fun consecutiveFailuresBackOffThenRequireResumeAndAnExitedPredecessor() {
        val writer=WriterRecovery()
        assertEquals(listOf(25L,50L,100L,null),List(4) { writer.outputFailure() })
        assertTrue(writer.unavailable)
        assertFalse(writer.takeRestart(previousAlive=false,closed=false))
        writer.resume()
        assertFalse(writer.takeRestart(previousAlive=true,closed=false))
        assertTrue(writer.takeRestart(previousAlive=false,closed=false))
        assertFalse(writer.unavailable)
        assertFalse(writer.takeRestart(previousAlive=false,closed=false))
        assertEquals(25L,writer.outputFailure())
    }

    @Test fun closeAndInvalidBanksNeverStartNewWriters() {
        val writer=WriterRecovery()
        repeat(4) { writer.outputFailure() }
        writer.resume()
        assertFalse(writer.takeRestart(previousAlive=false,closed=true))
        val invalid=WriterRecovery()
        invalid.invalidAssets()
        invalid.resume()
        assertTrue(invalid.unavailable)
        assertFalse(invalid.takeRestart(previousAlive=false,closed=false))
    }

    @Test fun variableBatchSizesCannotSkipSpaceChecksOrOverwriteLowSpaceFiles() {
        val space=CaptureSpace()
        val probes=mutableListOf<Int>()
        fun drain(total:Int)=space.available(total) { probes.add(total); Long.MAX_VALUE }
        assertTrue(drain(0))
        for(total in 8..3090 step 16)assertTrue(drain(total))
        assertEquals(listOf(0,1032,2056,3080),probes)
        assertTrue(drain(4096))
        assertTrue(drain(6500))
        assertTrue(drain(6501))
        assertEquals(listOf(4096,6500),probes.takeLast(2))
        assertFalse(space.available(7170) { 159L*1024*1024 })
        assertFalse(CaptureSpace().available(0) { 0L })
    }

    @Test fun firstCrossingStopsCaptureDespiteTheOldModuloCounterexample() {
        val space=CaptureSpace()
        val totals=mutableListOf<Int>()
        var count=0
        while(space.available(count) { totals.add(count); if(count==0)Long.MAX_VALUE else 0L }) {
            count+=if(count==0)8 else 16
            assertTrue(count<2048)
        }
        assertEquals(listOf(0,1032),totals)
    }
}
