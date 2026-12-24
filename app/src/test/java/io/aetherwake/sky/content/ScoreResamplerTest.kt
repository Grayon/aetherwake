package io.aetherwake.sky.content

import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class ScoreResamplerTest {
    private fun convert(pcm:ShortArray,packet:Int,capacity:Int=pcm.size):ShortArray {
        val out=ShortArray(2*capacity)
        val src=ScoreResampler(out)
        for(i in pcm.indices step packet*2)
            src.put(ShortBuffer.wrap(pcm,i,minOf(packet*2,pcm.size-i)))
        src.finish()
        assertEquals(minOf(capacity,(pcm.size/2*160+73)/147),src.frames)
        return out.copyOf(src.frames*2)
    }

    @Test fun packetBoundariesAndTailPreserveEveryFrame() {
        val pcm=ShortArray(2*11317){(it*8293).toShort()}
        val reference=convert(pcm,11317)
        for(n in listOf(1,128,257,1024,4096))assertArrayEquals(reference,convert(pcm,n))
        assertArrayEquals(reference.copyOf(9600),convert(pcm,1024,4800))
        for(n in 1..147)convert(pcm.copyOf(2*n),7)
    }

    @Test fun stereoInterpolationHasNoCrossfeedOrTimeShift() {
        val input=ShortArray(4410*2)
        input[147*2]=24567
        val out=convert(input,113)
        assertEquals(24567,out[160*2].toInt())
        for(i in 1 until out.size step 2)assertEquals(0,out[i].toInt())
        val full=convert(ShortArray(2940){if(it%2==0)Short.MAX_VALUE else Short.MIN_VALUE},96)
        for(i in 100 until full.size-100 step 2) {
            assertEquals(32767,full[i].toInt())
            assertEquals(-32768,full[i+1].toInt())
        }
    }

    @Test fun passbandIncludesTheTopOctave() {
        fun tone(i:Int,hz:Int)=24000*sin(2*PI*(if(i%2==0)997 else 20000)*(i/2)/hz)
        val input=ShortArray(44100*2){tone(it,44100).roundToInt().toShort()}
        val out=convert(input,1024)
        assertEquals(48000*2,out.size)
        for(ch in 0..1) {
            var error=0.0
            for(i in 96+ch until out.size-96 step 2) {
                val delta=out[i]-tone(i,48000)
                error+=delta*delta
            }
            val rms=sqrt(error/(48000-96))
            assertTrue("channel $ch RMS error $rms PCM units",rms<1.5)
        }
    }
}
