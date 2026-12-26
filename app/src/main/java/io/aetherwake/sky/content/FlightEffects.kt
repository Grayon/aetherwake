package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Debug
import android.os.Process
import android.os.SystemClock.elapsedRealtimeNanos
import android.util.Log
import java.util.concurrent.CancellationException

/** The score and the entire sound field leave on the same 48 kHz clock. */
internal class FlightEffects(context:Context,private val score:FlightScore) {
    private val app=context.applicationContext
    private val debuggable=(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)!=0
    private val names=FlightFx.entries.map { app.resources.getResourceEntryName(it.resource) }
    fun name(sample:FlightFx)=names[sample.ordinal]
    private var queue=FxQueue()
    private val recovery=WriterRecovery()
    private val timings=if(debuggable)WriterTimings() else null
    private val master=StereoBus()
    private val signal=Object()
    @Volatile private var paused=true
    @Volatile private var closed=false
    @Volatile var immersion=0f
    private val capture=AudioPrint.open(app)
    private val sfxCapture=withRollback({ capture?.close() }) {
        AudioPrint.open(app,CaptureFlags.SFX_FILE,CaptureFlags.SFX_OUTPUT)
    }
    private var writer=withRollback({ closeAll({ sfxCapture?.close() }, { capture?.close() }) }) { startWriter() }

    private fun startWriter()=Thread({ stream() },"Aetherwake FX").apply { start() }

    fun play(sample:FlightFx,l:Float,r:Float,priority:Int,rate:Float=1f,loop:Boolean=false,direction:Int=0):Int {
        if(paused || closed || recovery.unavailable)return 0
        return queue.play(sample.ordinal,l,r,priority,loop,rate,direction)
    }

    fun change(id:Int,l:Float,r:Float,rate:Float=1f,direction:Int=0)=queue.change(id,l,r,rate,direction)
    fun stop(id:Int):Boolean=queue.stop(id)
    fun reset():Boolean=queue.reset()
    fun pause() { paused=true }
    fun resume() {
        synchronized(signal) {
            if(closed)return
            recovery.resume()
            queue.retryPending()
            paused=false
            signal.notifyAll()
        }
    }

    /** Called only by the producer. A replacement starts with no voice IDs. */
    fun tick():Boolean {
        if(closed || paused)return false
        if(recovery.takeRestart(writer.isAlive,closed)) {
            queue=FxQueue()
            master.clear()
            writer=startWriter()
            return true
        }
        queue.retryPending()
        return false
    }

    fun close() {
        synchronized(signal) {
            closed=true
            signal.notifyAll()
        }
        closeAll({ sfxCapture?.close() }, { capture?.close() })
    }

    private fun stream() {
        val mixer=try {
            val pcm=FxBank.load(app.assets.open(FxBank.FILE),names)
            if(closed)return
            FxMixer(pcm,Hrtf.load(app.assets.open(Hrtf.FILE)))
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            recovery.invalidAssets()
            closeAll({ sfxCapture?.close() }, { capture?.close() })
            Log.e("Aetherwake","Invalid sound bank or filters",e)
            return
        }
        while(!closed) {
            try {
                output(mixer)
            } catch(e:CancellationException) {
                throw e
            } catch(e:Exception) {
                if(closed)return
                val delay=recovery.outputFailure()
                if(delay==null) {
                    Log.e("Aetherwake","Audio output unavailable until resume",e)
                    return
                }
                // Never hold a native track or block the Stage during backoff.
                synchronized(signal) { if(!closed)signal.wait(delay) }
            }
        }
    }

    private fun output(mixer:FxMixer) {
        val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .setIsContentSpatialized(true)
            .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER).build()
        val format=AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(FxBank.HZ).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val minimum=AudioTrack.getMinBufferSize(FxBank.HZ,format.channelMask,format.encoding)
        require(minimum>0)
        val minimumFrames=(minimum+7)/8
        val track=AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(6144,minimumFrames)*8).build()
        try {
            write(track,mixer,minimumFrames)
        } finally {
            track.release()
        }
    }

    private fun write(track:AudioTrack,mixer:FxMixer,minimumFrames:Int) {
        val block=FloatArray(2*480)
        val water=WaterFilter()
        // Fast mixer may not be available on a virtual device. Keep at
        // least two 10 ms writes queued and a larger reserve for slow sinks.
        val fast=track.performanceMode==AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
        val goal=if(fast)1440 else maxOf(2304,minimumFrames)
        val buffer=track.setBufferSizeInFrames(goal)
        var previous=0
        var started=false
        var blocks=0
        if(debuggable)Log.i("Aetherwake","FX ready samples=${names.size} hz=${track.sampleRate} buffer=$buffer fast=$fast")
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        while(!closed) {
            if(paused) {
                if(started) {
                    track.pause()
                    track.flush()
                    master.clear()
                    started=false
                    report(mixer,track)
                }
                synchronized(signal) {
                    while(!closed && paused)signal.wait()
                }
                continue
            }
            val cpuStart=if(timings!=null)timings.cpu { Debug.threadCpuTimeNanos() } else -1L
            val ns=elapsedRealtimeNanos()
            queue.drain(mixer)
            mixer.sum(block,480)
            water.process(block,immersion)
            sfxCapture?.offer(ns,block)
            score.render(block,480,ns)
            master.process(block,480)
            capture?.offer(ns,block)
            if(timings!=null) {
                val wall=elapsedRealtimeNanos()-ns
                timings.mixed(wall,cpuStart,timings.cpu { Debug.threadCpuTimeNanos() })
            }
            var writeNs=0L
            var offset=0
            while(offset<block.size && !closed && !paused) {
                val start=if(timings!=null)elapsedRealtimeNanos() else 0L
                val written=track.write(block,offset,block.size-offset,AudioTrack.WRITE_BLOCKING)
                if(timings!=null)writeNs+=elapsedRealtimeNanos()-start
                check(written>0) { "Audio output returned $written" }
                offset+=written
                if(!started) {
                    track.play()
                    started=true
                }
            }
            if(offset>0)timings?.written(writeNs)
            if(offset==block.size)recovery.healthyBlock()
            // Allow another output quantum after an actual starvation. Keep
            // normal input latency low on devices that never need the reserve.
            if(++blocks%100==0) {
                val count=track.underrunCount
                if(count>previous) {
                    val size=track.bufferSizeInFrames
                    if(size<track.bufferCapacityInFrames)
                        track.setBufferSizeInFrames(minOf(size+960,track.bufferCapacityInFrames))
                    previous=count
                }
                if(blocks%3000==0)report(mixer,track)
            }
        }
        report(mixer,track)
    }

    private fun report(m:FxMixer,t:AudioTrack) {
        val stats=timings ?: return
        Log.i("Aetherwake","FX voices=${m.peakVoices} minGain=${master.minGain} dropped=${m.dropped} "+
            "overflow=${queue.overflow} underruns=${t.underrunCount} buffer=${t.bufferSizeInFrames} "+
            "scoreDry=${score.dryBlocks} mixUs=${stats.mixUs} late=${stats.late} max=${master.maxInput} "+
            "blocks=${stats.blocks} cpuUs=${stats.cpuUs} writeUs=${stats.writeUs} "+
            "mixCpuUs=${stats.mixCpuUs} mixWriteUs=${stats.mixWriteUs}")
    }
}
