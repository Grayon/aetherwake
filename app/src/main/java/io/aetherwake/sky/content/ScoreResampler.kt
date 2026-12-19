package io.aetherwake.sky.content

import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Stereo 44.1 -> 48 kHz. Integer phase keeps the soundtrack sample-accurate
 * across packet boundaries, with no filter delay in the published frames. */
internal class ScoreResampler(private val dst:ShortArray) {
    private val buffer=ShortArray((4096+TAPS)*2)
    private var used=TAPS-2 // zero history to the left of the first sample
    private var phase=0
    private var inputFrames=0
    var frames=0
        private set
    val full get()=frames==dst.size/2

    fun put(pcm:ShortBuffer) {
        require(pcm.remaining()%2==0)
        while(pcm.hasRemaining() && !full) {
            val n=minOf(pcm.remaining(),buffer.size-used)
            pcm.get(buffer,used,n)
            used+=n
            inputFrames+=n/2
            render(dst.size/2)
        }
    }

    fun finish() {
        if(full)return
        val count=((inputFrames.toLong()*UP+DOWN/2)/DOWN).toInt()
        buffer.fill(0,used,used+TAPS)
        used+=TAPS
        render(minOf(count,dst.size/2))
    }

    private fun render(limit:Int) {
        var src=0
        var out=frames*2
        var p=phase
        while(src+TAPS*2<=used && out<limit*2) {
            var left=0f
            var right=0f
            var k=p*TAPS
            var i=src
            val end=src+TAPS*2
            while(i<end) {
                val w=kernel[k++]
                left+=w*buffer[i++]
                right+=w*buffer[i++]
            }
            dst[out++]=left.roundToInt().coerceIn(-32768,32767).toShort()
            dst[out++]=right.roundToInt().coerceIn(-32768,32767).toShort()
            p+=DOWN
            if(p>=UP) {
                p-=UP
                src+=2
            }
        }
        phase=p
        frames=out/2
        if(src>0) {
            buffer.copyInto(buffer,0,src,used)
            used-=src
        }
    }

    private companion object {
        const val UP=160
        const val DOWN=147
        const val TAPS=64

        // Windowed sinc at the input Nyquist. Kaiser beta 8.8. Each phase
        // has unit DC gain and shares its coefficients between both ears.
        val kernel=FloatArray(UP*TAPS).also { table ->
            for(p in 0 until UP) {
                var sum=0.0
                for(i in 0 until TAPS) {
                    val x=i-(TAPS/2-1)-p.toDouble()/UP
                    val z=x*2/TAPS
                    val sinc=if(x==0.0)1.0 else sin(PI*x)/(PI*x)
                    val value=sinc*i0(8.8*sqrt(1-z*z))
                    table[p*TAPS+i]=value.toFloat()
                    sum+=value
                }
                for(i in 0 until TAPS)table[p*TAPS+i]/=sum.toFloat()
            }
        }

        private fun i0(x:Double):Double {
            var sum=1.0
            var term=1.0
            for(i in 1..19) {
                term*=x*x/(4*i*i)
                sum+=term
            }
            return sum
        }
    }
}
