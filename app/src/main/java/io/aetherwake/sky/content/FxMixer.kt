package io.aetherwake.sky.content

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Single audio thread. Sources are immutable 48 kHz, stereo, interleaved PCM16. */
internal class FxMixer(private val sources:Array<ShortArray>,hrtf:Hrtf?=null) {
    private companion object {
        const val PCM=1f/32768f
        const val RAMP=384     // 8 ms
        const val RELEASE=96   // 2 ms
        const val FILTER_TAIL=68
        const val BLOCK=480
        const val KNEE=.7943282f // -2 dBFS
        const val ROOM=.975f-KNEE
    }

    private class Voice(val emitter:HrtfEmitter?) {
        var spatial=false
        var drain=0
        var id=0
        var sample=0
        var priority=0
        var age=0L
        var loop=false
        var started=false
        var releasing=false
        var position=0.0
        var left=0f
        var right=0f
        var rate=1.0
        var remaining=0
        var targetL=0f
        var targetR=0f
        var targetRate=1.0
        var dl=0f
        var dr=0f
        var step=0.0

        fun ramp(l:Float,r:Float,speed:Double,frames:Int) {
            targetL=l
            targetR=r
            targetRate=speed
            dl=(l-left)/frames
            dr=(r-right)/frames
            step=(speed-rate)/frames
            remaining=frames
        }

        fun release() {
            if(releasing)return
            releasing=true
            if(spatial)drain=RELEASE+FILTER_TAIL
            ramp(0f,0f,rate,RELEASE)
        }

        /** Add to dst, returning false at the exact end of the source or release. */
        fun mix(src:ShortArray,dst:FloatArray,frames:Int):Boolean {
            started=true
            if(loop && remaining==0 && left==0f && right==0f) {
                position=(position+frames*rate)%(src.size/2)
                return true
            }
            var i=0
            val end=frames*2
            // Keep a fractional phase when settling back onto 1x after a pitch bend.
            if(rate==1.0 && remaining==0 && position==position.toInt().toDouble()) {
                var j=position.toInt()*2
                while(i<end) {
                    val stop=i+min(end-i,src.size-j)
                    while(i<stop) {
                        dst[i]+=src[j]*left
                        dst[i+1]+=src[j+1]*right
                        i+=2
                        j+=2
                    }
                    if(j==src.size) {
                        if(!loop)return false
                        j=0
                    }
                }
                position=(j/2).toDouble()
                return true
            }
            val length=src.size/2
            var phase=position
            while(i<end) {
                val frame=phase.toInt()
                val f=(phase-frame).toFloat()
                val j=frame*2
                val next=if(j+2<src.size)j+2 else if(loop)0 else j
                dst[i]+=(src[j]+(src[next]-src[j])*f)*left
                dst[i+1]+=(src[j+1]+(src[next+1]-src[j+1])*f)*right
                phase+=rate
                if(phase>=length) {
                    if(!loop)return false
                    phase%=length
                }
                if(remaining>0) {
                    remaining--
                    if(remaining==0) {
                        if(releasing)return false
                        left=targetL
                        right=targetR
                        rate=targetRate
                    } else {
                        left+=dl
                        right+=dr
                        rate+=step
                    }
                }
                i+=2
            }
            position=phase
            return true
        }
    }

    private val voices=Array(24){Voice(hrtf?.create())}
    // One shared dry buffer. Large offline renders also use a block for output
    // because each emitter adds at offset zero.
    private val scratch=FloatArray(if(hrtf!=null)BLOCK*2 else 0)
    private val block=FloatArray(scratch.size)
    // Pre-render a stolen voice's final samples so its slot can start the new attack now.
    private val tail=FloatArray((RELEASE+FILTER_TAIL)*2)
    private var pending=0
    private var sequence=0L
    var active=0
        private set
    var peakVoices=0
        private set
    var dropped=0
        private set
    var peak=0f
        private set

    private fun slot(priority:Int):Voice? {
        var oldest:Voice?=null
        var fading:Voice?=null
        for(v in voices) {
            if(v.id==0)return v
            if(v.releasing) {
                fading=v
                continue
            }
            if(v.loop || v.priority>priority)continue
            if(oldest==null || v.priority<oldest.priority ||
                v.priority==oldest.priority && v.age<oldest.age)oldest=v
        }
        return fading ?: oldest
    }

    private fun add(v:Voice,dst:FloatArray,frames:Int):Boolean {
        if(!v.spatial)return v.mix(sources[v.sample],dst,frames)
        // One-shots have a silent guard. An interrupted sound instead needs
        // to feed zeros through the filter after the 2 ms dry release.
        val count=if(v.releasing)min(frames,v.drain) else frames
        scratch.fill(0f,0,2*count)
        val live=(!v.releasing || v.remaining>0) && v.mix(sources[v.sample],scratch,count)
        v.emitter!!.mix(scratch,dst,count)
        if(!v.releasing)return live
        if(!live)v.remaining=0
        v.drain-=count
        return v.drain>0
    }

    fun play(id:Int,sample:Int,left:Float,right:Float,priority:Int,loop:Boolean,rate:Float,direction:Int=0) {
        if(id<=0 || sample !in sources.indices || sources[sample].size<2 ||
            sources[sample].size%2!=0 || !left.isFinite() || !right.isFinite() || !rate.isFinite()) {
            dropped++
            return
        }
        val v=slot(priority)
        if(v==null) {
            dropped++
            return
        }
        if(v.id==0) {
            active++
            peakVoices=max(peakVoices,active)
        } else {
            if(!v.releasing)dropped++
            if(v.started) {
                v.release()
                val frames=if(v.spatial)v.drain else RELEASE
                add(v,tail,frames)
                pending=max(pending,frames*2)
            }
        }
        v.spatial=direction>0 && v.emitter!=null
        if(v.spatial)v.emitter!!.start(direction)
        v.id=id
        v.sample=sample
        v.priority=priority
        v.age=sequence++
        v.loop=loop
        v.started=false
        v.releasing=false
        v.position=0.0
        v.remaining=0
        v.left=left.coerceIn(0f,1f)*PCM
        v.right=right.coerceIn(0f,1f)*PCM
        v.rate=rate.coerceIn(.5f,2f).toDouble()
    }

    fun change(id:Int,left:Float,right:Float,rate:Float,direction:Int=0) {
        if(id<=0 || !left.isFinite() || !right.isFinite() || !rate.isFinite())return
        for(v in voices)if(v.id==id && !v.releasing) {
            // A bearing-only change must also reach the emitter.
            if(direction>0 && v.emitter!=null) {
                if(v.spatial)v.emitter.move(direction) else v.emitter.start(direction)
                v.spatial=true
            } else v.spatial=false
            val l=left.coerceIn(0f,1f)*PCM
            val r=right.coerceIn(0f,1f)*PCM
            val speed=rate.coerceIn(.5f,2f).toDouble()
            if(v.remaining>0 && l==v.targetL && r==v.targetR && speed==v.targetRate)return
            if(v.remaining==0 && l==v.left && r==v.right && speed==v.rate)return
            v.ramp(l,r,speed,RAMP)
            return
        }
    }

    // These operations run only on the consumer. Retrying a command must
    // never restart an in-progress release or affect a different voice.
    fun stop(id:Int) {
        if(id<=0)return
        for(v in voices)if(v.id==id && !v.releasing) {
            if(v.started)v.release() else {
                v.id=0
                active--
            }
            return
        }
    }

    fun reset() {
        for(v in voices)v.id=0
        tail.fill(0f)
        pending=0
        active=0
        sequence=0
        peakVoices=0
        dropped=0
        peak=0f
    }

    fun render(dst:FloatArray,frames:Int) {
        sum(dst,frames)
        limit(dst,frames)
    }

    /** Clear dst and sum effects. A stereo score may be added before limit(). */
    fun sum(dst:FloatArray,frames:Int) {
        require(frames>=0 && frames<=dst.size/2)
        if(frames==0)return
        if(frames<=BLOCK || scratch.isEmpty()) {
            sumBlock(dst,frames)
            return
        }
        var offset=0
        while(offset<frames) {
            val n=min(frames-offset,BLOCK)
            sumBlock(block,n)
            block.copyInto(dst,2*offset,0,2*n)
            offset+=n
        }
    }

    private fun sumBlock(dst:FloatArray,frames:Int) {
        val end=frames*2
        val count=min(end,pending)
        if(count>0) {
            tail.copyInto(dst,0,0,count)
            tail.copyInto(tail,0,count,pending)
            pending-=count
            tail.fill(0f,pending,pending+count)
        }
        dst.fill(0f,count,end)
        for(v in voices)if(v.id!=0 && !add(v,dst,frames)) {
            v.id=0
            active--
        }
    }

    fun limit(dst:FloatArray,frames:Int) {
        require(frames>=0 && frames<=dst.size/2)
        val end=frames*2
        // Shared gain keeps the stereo image. The knee has unit slope at the join.
        var i=0
        while(i<end) {
            val p=max(abs(dst[i]),abs(dst[i+1]))
            if(p>peak)peak=p
            if(p>KNEE) {
                val excess=p-KNEE
                val gain=(KNEE+ROOM*excess/(ROOM+excess))/p
                dst[i]*=gain
                dst[i+1]*=gain
            }
            i+=2
        }
    }
}
