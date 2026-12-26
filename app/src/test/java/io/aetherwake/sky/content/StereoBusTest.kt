package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class StereoBusTest {
    @Test fun crossingSurfacePreservesDirectionAndSoftensOnlyHighFrequencies() {
        val filter=WaterFilter()
        val signal=FloatArray(960){i->if(i%2==0).4f else if(i%4==1).3f else -.3f}
        val block=signal.copyOf()
        filter.process(block,0f)
        assertArrayEquals(signal,block,0f)
        filter.process(block,1f)
        assertEquals(.30f,block[1],.001f)
        assertEquals(.40f,block[958],.0001f)
        assertTrue(abs(block[959]) in .06f.. .08f)
        signal.copyInto(block)
        filter.process(block,0f)
        assertEquals(.30f,abs(block[959]),.0001f)
        block.fill(0f)
        filter.process(block,1f)
        assertTrue(block.all { it==0f })
    }

    @Test fun transparentAtNormalLevelWithFixedThreeMillisecondDelay() {
        val x=FloatArray(4800) { .26f*sin(it*.231f) }
        val out=x.copyOf()
        val bus=StereoBus()
        bus.process(out,out.size/2)
        assertArrayEquals(FloatArray(288),out.copyOf(288),0f)
        assertArrayEquals(x.copyOf(x.size-288),out.copyOfRange(288,out.size),0f)
        assertEquals(1f,bus.minGain,0f)
    }
    @Test fun linkedEnvelopeHoldsBassAndNeverRecentresLoudSide() {
        val bus=StereoBus()
        val x=FloatArray(2*480)
        var tested=0
        var frame=0
        var lastGain=1f
        var maxJump=0f
        repeat(120) { block ->
            for(i in 0..479) {
                val t=(frame+i)/48000.0
                val wave=(if(t in .01.. .40)3f else .12f)*sin(2*PI*t*49.0).toFloat()
                x[i*2]=wave
                x[i*2+1]=wave*-.25f
            }
            bus.process(x,480)
            for(i in 0..479) {
                assertEquals(x[i*2]*-.25f,x[i*2+1],.00001f)
                assertTrue(abs(x[i*2])<.856f)
                if(block in 5..37) {
                    val t=(frame+i-144)/48000.0
                    val raw=3f*sin(2*PI*t*49.0).toFloat()
                    if(abs(raw)>.07f) {
                        val now=x[i*2]/raw
                        if(tested++>0)maxJump=max(maxJump,abs(now-lastGain))
                        lastGain=now
                    }
                }
            }
            frame+=480
        }
        assertTrue(tested>14000 && maxJump<.0004f)
        assertTrue(bus.minGain in .28f.. .29f)
        assertEquals(3f,bus.maxInput,.0001f)
        bus.clear()
        x.fill(0f)
        bus.process(x,480)
        assertTrue(x.all{it==0f})
    }
    @Test fun isolatedTransientGetsProtectedAcrossBlockBoundary() {
        val bus=StereoBus()
        val block=FloatArray(960)
        block[958]=16f
        bus.process(block,480)
        assertTrue(block.all{it==0f})
        bus.process(block,480)
        assertTrue(block[286] in .847f.. .855f)
        assertEquals(0f,block[287],0f)
    }
}
