package io.aetherwake.sky.content

import kotlin.math.abs
import kotlin.math.max

/** One pole per ear at 1.25 kHz with a dry path for the lock transient.
 * Interpolate over one writer block. Music enters downstream of the water. */
internal class WaterFilter {
    private var left=0f
    private var right=0f
    private var wet=0f

    fun process(x:FloatArray,immersion:Float) {
        val target=.82f*immersion.coerceIn(0f,1f)
        if(wet==0f && target==0f)return
        val step=(target-wet)/(x.size/2)
        var i=0
        while(i<x.size) {
            val l=x[i]
            val r=x[i+1]
            left+=.151f*(l-left)
            right+=.151f*(r-right)
            wet+=step
            x[i]=l+wet*(left-l)
            x[i+1]=r+wet*(right-r)
            i+=2
        }
        wet=target
        if(wet==0f){left=0f;right=0f}
    }
}

/**
 * Last stage before the 48 kHz output. The two ears receive the same gain.
 * Look ahead 3 ms, keeping the strongest peak across another 12 ms of
 * positive/negative bass lobes. No gain change in quiet passages.
 */
internal class StereoBus {
    private val audio=FloatArray(512)
    private val peaks=FloatArray(1024)
    private val times=IntArray(1024)
    private var index=0
    private var first=0
    private var end=0
    private var gain=1f
    var maxInput=0f
        private set
    var minGain=1f
        private set

    fun clear() {
        audio.fill(0f)
        index=0
        first=0
        end=0
        gain=1f
    }

    fun process(x:FloatArray,n:Int) {
        var at=0
        while(at<2*n) {
            val i=(index and 255)*2
            val l=x[at]
            val r=x[at+1]
            audio[i]=l
            audio[i+1]=r
            // Include a cubic half-sample estimate on each channel. Validate
            // the final print independently with longer oversampling filters.
            val j=(i-2) and 511
            val k=(i-4) and 511
            val h=(i-6) and 511
            val halfL=(9f*(audio[j]+audio[k])-l-audio[h])*.0625f
            val halfR=(9f*(audio[j+1]+audio[k+1])-r-audio[h+1])*.0625f
            val p=max(max(abs(l),abs(r)),max(abs(halfL),abs(halfR)))
            maxInput=max(maxInput,p)

            // A monotone peak queue. Only store events above the design
            // ceiling, so most of the flight doesn't touch the queue at all.
            if(first!=end && index-times[first]>720)first=(first+1) and 1023
            if(p>.847f) {
                while(first!=end && peaks[(end-1) and 1023]<=p)end=(end-1) and 1023
                peaks[end]=p
                times[end]=index
                end=(end+1) and 1023
            }
            val target=if(first==end)1f else .847f/peaks[first]
            if(target!=gain) {
                gain+=(target-gain)*(if(target<gain).054f else .00029f)
                if(gain>.99998f && target==1f)gain=1f
                if(gain<minGain)minGain=gain
            }
            val delayed=((index-144) and 255)*2
            x[at]=audio[delayed]*gain
            x[at+1]=audio[delayed+1]*gain
            index++
            at+=2
        }
    }
}
