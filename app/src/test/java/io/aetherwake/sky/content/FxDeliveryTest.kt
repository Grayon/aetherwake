package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test

class FxDeliveryTest {
    private val queue=FxQueue()
    private val mixer=FxMixer(arrayOf(ShortArray(16) { 8192 }))
    private val out=FloatArray(960)
    private fun loop()=queue.play(0,1f,1f,4,true,1f)
    private fun drain() {
        queue.drain(mixer)
        mixer.render(out,480)
    }

    @Test fun twoRejectedStopsSurviveUntilTheNextProducerTick() {
        val first=loop()
        val second=loop()
        repeat(509) { assertTrue(queue.change(first,1f,1f,1f)) }
        assertFalse(queue.stop(first))
        assertFalse(queue.stop(second))
        assertFalse(queue.retryPending())
        drain()
        assertEquals(2,mixer.active)
        assertTrue(out.last()>0f)
        assertEquals(0,loop())
        assertTrue(queue.retryPending())
        drain()
        assertEquals(0,mixer.active)
        assertEquals(0f,out.last(),0f)
        drain()
        assertArrayEquals(FloatArray(out.size),out,0f)
    }

    @Test fun saturatedResetSupersedesStopsAndCannotEraseANewGenerationLoop() {
        val old=loop()
        repeat(510) { assertTrue(queue.change(old,.5f,.5f,1f)) }
        assertFalse(queue.stop(old))
        assertFalse(queue.reset())
        repeat(3) { assertFalse(queue.retryPending()) }
        drain()
        assertEquals(1,mixer.active)
        assertEquals(0,loop())
        assertFalse(queue.change(old,.8f,.8f,1f))
        assertTrue(queue.retryPending())
        val fresh=loop()
        assertTrue(fresh>old)
        repeat(3) {
            assertTrue(queue.retryPending())
            drain()
            assertEquals(1,mixer.active)
            assertEquals(.25f,out.last(),0f)
        }
        assertTrue(queue.stop(fresh))
        drain()
        assertEquals(0,mixer.active)
    }

    @Test fun resetAloneSilencesAProtectedLoopAfterOverflow() {
        val id=loop()
        repeat(510) { queue.change(id,1f,1f,1f) }
        assertFalse(queue.reset())
        drain()
        assertTrue(queue.retryPending())
        drain()
        assertEquals(0,mixer.active)
        assertArrayEquals(FloatArray(out.size),out,0f)
    }
}
