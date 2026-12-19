package io.aetherwake.sky.content

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Head-relative filters derived from the MIT KEMAR diffuse measurements
 * by Bill Gardner and Keith Martin, MIT Media Lab (1994). See headphones.py.
 * The first 260 Hz keep unit pressure gain. Timing and pinna spectra are
 * treated separately, so a lateral blast still has a solid low end.
 */
internal class Hrtf private constructor(
    internal val taps:FloatArray,internal val lag:IntArray
) {
    fun create()=HrtfEmitter(this)
    companion object {
        const val FILE="audio/flight.awhr"
        private const val COUNT=37*37
        const val LENGTH=32

        fun load(input:InputStream):Hrtf {
            val data=ByteBuffer.wrap(input.use{it.readBytes()}).order(ByteOrder.LITTLE_ENDIAN)
            require(data.int==0x52485741 && data.int==48_000 && data.int==LENGTH && data.int==COUNT)
            val taps=FloatArray(COUNT*LENGTH*2)
            val lag=IntArray(COUNT)
            for(k in 0 until COUNT) {
                lag[k]=data.int
                require(lag[k] in 0..36)
                for(ear in 0..1) {
                    var dc=0f
                    for(j in 0 until LENGTH) {
                        val f=data.float
                        require(f.isFinite() && abs(f)<3f)
                        taps[(k*2+ear)*LENGTH+j]=f
                        dc+=f
                    }
                    require(abs(dc-1)<.0001f)
                }
            }
            require(!data.hasRemaining())
            return Hrtf(taps,lag)
        }

        // Flight uses +X right, +Y up and -Z forward. Reserve zero for
        // head-locked stereo (music, lock confirmation and room tone).
        fun direction(x:Float,y:Float,z:Float):Int {
            val az=atan2(x,-z)
            val el=atan2(y,sqrt(x*x+z*z))
            return ((el*36/PI).roundToInt().coerceIn(-18,18)+18)*73+
                (az*36/PI).roundToInt().coerceIn(-36,36)+37
        }
    }
}

/** Audio-thread state. The mirrored delay line allows contiguous FIR reads.
 * Crossfade old and new kernels over 5 ms, including their acoustic delays. */
internal class HrtfEmitter(private val table:Hrtf) {
    private class Pair {
        var bin=0
        var left=0
        var right=0
        var lDelay=0
        var rDelay=0

        fun set(direction:Int,table:Hrtf) {
            bin=direction
            val az=(direction-1)%73-36
            val k=(direction-1)/73*37+abs(az)
            val lag=table.lag[k]
            val far=18+(lag+1)/2
            val near=18-lag/2
            left=(k*2+if(az<0)1 else 0)*Hrtf.LENGTH
            right=(k*2+if(az<0)0 else 1)*Hrtf.LENGTH
            lDelay=if(az<0)near else far
            rDelay=if(az<0)far else near
        }
    }
    private val ring=FloatArray(256)
    private val diffuse=FloatArray(128)
    private var head=0
    private var current=Pair()
    private var target=Pair()
    private var fade=0

    fun start(direction:Int) {
        current.set(direction,table)
        fade=0
        head=0
        ring.fill(0f)
        diffuse.fill(0f)
    }

    fun move(direction:Int) {
        if(direction<=0 || direction==(if(fade>0)target.bin else current.bin))return
        if(fade in 1..120)swap()
        if(direction==current.bin) {
            fade=0
        } else {
            target.set(direction,table)
            fade=240
        }
    }

    private fun swap() {
        val old=current
        current=target
        target=old
    }

    private fun fir(p:Int,base:Int):Float {
        val h=table.taps
        val x=ring
        var y=0f
        var i=0
        while(i<Hrtf.LENGTH) {
            y+=x[p+i]*h[base+i]+x[p+i+1]*h[base+i+1]+
                x[p+i+2]*h[base+i+2]+x[p+i+3]*h[base+i+3]
            i+=4
        }
        return y
    }

    fun mix(src:FloatArray,dst:FloatArray,frames:Int) {
        var i=0
        while(i<2*frames) {
            head=(head-1) and 127
            val mono=.5f*(src[i]+src[i+1])
            ring[head]=mono
            ring[head+128]=mono
            // Retain part of the printed stereo reflections around the point.
            diffuse[head]=.12f*(src[i]-src[i+1])
            val side=diffuse[(head+18) and 127]
            var l=fir(head+current.lDelay,current.left)
            var r=fir(head+current.rDelay,current.right)
            if(fade>0) {
                val x=1f-(--fade)/240f
                val v=x*x*(3f-2f*x)
                l+=v*(fir(head+target.lDelay,target.left)-l)
                r+=v*(fir(head+target.rDelay,target.right)-r)
                if(fade==0)swap()
            }
            dst[i]+=l+side
            dst[i+1]+=r-side
            i+=2
        }
    }
}
