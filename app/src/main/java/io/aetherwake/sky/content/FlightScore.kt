package io.aetherwake.sky.content

import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ease out small differences between game time and the device audio clock.
 * Never restart a phrase, skip a beat or retune a note to chase a late frame. */
internal class ScoreClock {
    private var speed=1f
    fun rate(errorSeconds:Float):Float {
        val correction=when {
            errorSeconds<-.065f -> max(-.070f,(errorSeconds+.065f)*.118f)
            errorSeconds>.065f -> min(.018f,(errorSeconds-.065f)*.118f)
            else -> 0f
        }
        speed+=(1f+correction-speed)*.031f
        if(correction==0f && abs(speed-1f)<.0005f)speed=1f
        return speed
    }
}

/** Android owns the decoder thread and device clock. Tests can publish a
 * prefix and fail the same request deterministically on the calling thread. */
internal interface ScoreWorker {
    fun post(task:()->Unit):Boolean
    fun decode(resource:Int,data:ShortArray,publish:(Int)->Boolean):Int
    fun now():Long
    fun report(message:String,error:Exception?=null)
    fun close()
}

/** The Stage requests at most two neighbouring sections. Decode the next
 * movement on a worker, and mix both at the very same clock as combat. */
internal class FlightScore(
    private val tracks:IntArray,private val starts:FloatArray,private val worker:ScoreWorker
) {
    private val sections=arrayOfNulls<Layer>(tracks.size)
    private var generation=0
    @Volatile private var closed=false
    @Volatile private var plan:Plan?=null
    var dryBlocks=0
        private set

    private inner class Source(val index:Int,val epoch:Int) {
        val frames=((starts.getOrNull(index+1) ?: 2100f)-starts[index]).roundToInt()*48_000+76_800
        @Volatile private var alive=true
        @Volatile var ready=0
            private set
        @Volatile var need=0
        lateinit var data:ShortArray
        @Volatile var failed=false
            private set

        @Synchronized fun retire() { alive=false }

        @Synchronized private fun publish(count:Int):Boolean {
            if(!alive || closed || failed)return false
            ready=count
            return true
        }

        private fun fail(error:Exception) {
            synchronized(this) {
                if(!alive || closed)return
                failed=true
            }
            worker.report("Score $index decode failed",error)
        }

        init {
            if(!worker.post(::decode))fail(IllegalStateException("Score worker unavailable"))
        }

        private fun decode() {
            if(!alive || closed)return
            try {
                data=ShortArray(frames*2)
                val n=worker.decode(tracks[index],data) { count ->
                    // Pace long decodes. Leave a generous read-ahead and
                    // finish the current tail before the next pre-roll.
                    if(!publish(count))false else {
                        while(alive && !closed && count<frames-48_000 && count>need+9*48_000)
                            Thread.sleep(45)
                        alive && !closed
                    }
                }
                if(!alive || closed)return
                check(n>=frames-4800) { "Score $index truncated: $n / $frames" }
                if(publish(frames))worker.report("Score decoded index=$index frames=$n")
            } catch(e:CancellationException) {
                throw e
            } catch(e:Exception) {
                fail(e)
            }
        }
    }

    private inner class Layer(val source:Source,val epoch:Int) {
        private val music=ScoreStretch()
        private val clock=ScoreClock()
        var offset=0f
        @Volatile var started=0L
        var logged=false
        fun add(out:FloatArray,n:Int,now:Long,goal:Float,gain:Float,loop:Boolean,follow:Boolean) {
            val available=source.ready
            if(started==0L) {
                val at=if(loop)0 else (goal*48_000).roundToInt().coerceIn(0,source.frames)
                if(available<min(at+24_000,source.frames))return
                offset=at/48000f
                music.start(source.data,at,loop)
                music.render(out,0,1f,0f)
                started=now
            }
            val frame=music.position.toInt()
            if(available<source.frames && available<frame+9_600) {
                dryBlocks++
                if(available>=frame+5_760)music.render(out,n,1f,0f)
                return
            }
            val speed=if(follow)clock.rate(goal-frame/48000f) else 1f
            music.render(out,n,speed,gain)
        }
    }

    private class Plan(
        val lead:Layer,val tail:Layer?,val stamp:Long,val time:Float,
        val gain:Float,val entrance:Float,val loop:Boolean,val follow:Boolean
    )

    fun update(t:Float,track:Int,entrance:Float,level:Float,title:Boolean,follow:Boolean,trace:MixLog?) {
        if(closed)return
        for(i in sections.indices) {
            val active=i==track || i==track-1 && entrance<1f && sections[i]?.epoch==generation
            val upcoming=(!title && i==track+1 && starts[i]-t<5f)
            val old=sections[i]
            if(!active && !upcoming) {
                old?.source?.retire()
                sections[i]=null
                continue
            }
            // One attempt per section per generation. An in-flight source
            // reused across restart can also report its failure a tick later.
            val previous=old?.source
            val replace=previous!=null && previous.failed && previous.epoch!=generation
            if(replace)previous.retire()
            val layer=if(old!=null && old.epoch==generation && !replace)old else {
                val source=if(previous==null || replace)Source(i,generation) else previous
                Layer(source,generation).also { sections[i]=it }
            }
            layer.source.need=if(title)layer.source.frames else max(0,((t-starts[i])*48_000).roundToInt())
            val start=layer.started
            if(!layer.logged && start!=0L) {
                trace?.start(start,i,layer.offset,0f)
                worker.report("Score section=$i offset=${layer.offset} buffered=${layer.source.ready}")
                layer.logged=true
            }
        }
        val tail=if(entrance<1f)sections.getOrNull(track-1) else null
        plan=Plan(checkNotNull(sections[track]),tail,worker.now(),t,level,entrance,title,follow)
    }

    fun render(out:FloatArray,frames:Int,ns:Long) {
        val p=plan ?: return
        val delta=if(p.follow)((ns-p.stamp)/1e9f).coerceIn(0f,.055f) else 0f
        val t=p.time+delta
        val a=if(p.tail==null)1f else min(1f,p.entrance+delta/1.6f)
        p.tail?.let { tail ->
            tail.add(out,frames,ns,t-starts[tail.source.index],p.gain*kotlin.math.sqrt(1-a),false,p.follow)
        }
        p.lead.add(out,frames,ns,t-starts[p.lead.source.index],p.gain*kotlin.math.sqrt(a),p.loop,p.follow)
    }
    fun restart() {
        plan=null
        generation++
    }
    fun close() {
        if(closed)return
        closed=true
        plan=null
        for(layer in sections)layer?.source?.retire()
        sections.fill(null)
        worker.close()
    }
}
