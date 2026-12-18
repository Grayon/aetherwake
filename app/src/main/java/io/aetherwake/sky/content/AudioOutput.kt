package io.aetherwake.sky.content

/** Only the first mix with a valid pose knows whether this flight may be heard. */
internal class AudioOutput {
    enum class Change { NONE, PAUSE, WAKE }
    var active=false
        private set
    private var awake=false

    fun resume() { active=true }

    fun suspendAll():Change {
        active=false
        return mix(paused=true,muted=false)
    }

    fun mix(paused:Boolean,muted:Boolean):Change {
        val play=active && !paused && !muted
        if(play==awake)return Change.NONE
        awake=play
        return if(play)Change.WAKE else Change.PAUSE
    }
}

/** The writer counts contiguous failures. Only the Stage requests a new writer,
 * after the former thread has exited and a fresh audible mix has arrived. */
internal class WriterRecovery {
    private enum class Failure { OUTPUT, ASSETS }
    @Volatile private var failure:Failure?=null
    val unavailable get()=failure!=null
    private var consecutive=0
    private var requested=false

    fun healthyBlock() { consecutive=0 }

    fun outputFailure():Long? {
        if(consecutive>=3) {
            failure=Failure.OUTPUT
            return null
        }
        return 25L shl consecutive++
    }

    fun invalidAssets() { failure=Failure.ASSETS }

    fun resume() { requested=failure==Failure.OUTPUT }

    fun takeRestart(previousAlive:Boolean,closed:Boolean):Boolean {
        if(!requested || previousAlive || closed || failure!=Failure.OUTPUT)return false
        requested=false
        consecutive=0
        failure=null
        return true
    }
}

/** The capture writer may drain any number of packets at once. */
internal class CaptureSpace {
    private var nextCheck=0L

    fun available(packets:Int,usableBytes:()->Long):Boolean {
        if(packets<nextCheck)return true
        if(usableBytes()<160L*1024*1024)return false
        nextCheck=(packets/1024L+1)*1024L
        return true
    }
}

/** Single writer, debug builds only. Pair CPU and blocking write time with the
 * same worst wall-time mix, as well as reporting independent high-water marks. */
internal class WriterTimings {
    private var cpuAvailable = true
    private var worstWallNs = -1L
    private var worstBlock = false
    val mixUs get() = worstWallNs.coerceAtLeast(0) / 1000
    var blocks = 0L
        private set
    var late = 0L
        private set
    var cpuUs = -1L
        private set
    var mixCpuUs = -1L
        private set
    var writeUs = -1L
        private set
    var mixWriteUs = -1L
        private set

    inline fun cpu(read: () -> Long): Long {
        if (!cpuAvailable) return -1L
        val value = try {
            read()
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            -1L
        } catch (_: LinkageError) {
            -1L
        }
        if (value >= 0L) return value
        cpuAvailable = false
        return -1L
    }

    fun mixed(wallNs: Long, cpuStart: Long, cpuEnd: Long) {
        blocks++
        if (wallNs / 1000 > 10_000) late++
        val cpu = if (cpuStart >= 0 && cpuEnd >= cpuStart) (cpuEnd - cpuStart) / 1000 else -1L
        cpuUs = maxOf(cpuUs, cpu)
        worstBlock = wallNs > worstWallNs
        if (worstBlock) {
            worstWallNs = wallNs
            mixCpuUs = cpu
            mixWriteUs = -1L
        }
    }

    fun written(totalNs: Long) {
        val micros = totalNs / 1000
        writeUs = maxOf(writeUs, micros)
        if (worstBlock) mixWriteUs = micros
    }
}
