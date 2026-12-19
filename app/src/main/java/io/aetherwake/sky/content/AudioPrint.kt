package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Process
import android.util.Log
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import java.util.concurrent.locks.LockSupport

/**
 * Debug opt-in. Tap only the float samples this app supplies to AudioTrack.
 * There is no input device, microphone permission, pose or third-party audio.
 * Never allow the file system to block the audio writer.
 */
internal class AudioPrint private constructor(private val file:File) {
    private class Packet {
        private val bytes=ByteBuffer.allocate(8+2*480*4).order(ByteOrder.LITTLE_ENDIAN)
        private val pcm=bytes.apply { position(8) }.asFloatBuffer()
        fun fill(ns:Long,samples:FloatArray) {
            bytes.putLong(0,ns)
            pcm.position(0)
            pcm.put(samples)
        }
        fun write(out:BufferedOutputStream)=out.write(bytes.array())
    }
    private val ring=Array(256){Packet()}
    @Volatile private var read=0
    @Volatile private var write=0
    @Volatile private var closing=false
    private var lost=0
    private val worker=Thread({save()},"Aetherwake ${if(file.name=="voyage.awpc")"mix" else file.name} print").apply{start()}

    fun offer(ns:Long,samples:FloatArray) {
        if(closing)return
        val next=(write+1) and ring.lastIndex
        if(next==read){lost++;return}
        ring[write].fill(ns,samples)
        write=next
    }

    fun close() {
        closing=true
        LockSupport.unpark(worker)
    }

    private fun save() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val space=CaptureSpace()
            if(!space.available(0) { file.parentFile?.usableSpace ?: 0L })return
            BufferedOutputStream(FileOutputStream(file),128*1024).use { out ->
                val header=ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x43505741).putInt(48_000).putInt(480).putInt(2)
                out.write(header.array())
                var packets=0
                var dirty=true
                while(!closing || read!=write) {
                    val end=write
                    if(read==end) {
                        if(dirty){out.flush();dirty=false}
                        LockSupport.parkNanos(60_000_000L)
                        continue
                    }
                    while(read!=end) {
                        ring[read].write(out)
                        read=(read+1) and ring.lastIndex
                        packets++
                    }
                    dirty=true
                    if(packets>=225_000 || !space.available(packets) { file.usableSpace })break
                }
                val tag=if(file.name=="voyage.awpc")"Print complete" else "Print ${file.name} complete"
                Log.i("Aetherwake","$tag blocks=$packets lost=$lost")
            }
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            Log.w("Aetherwake","Stopping debug mix capture",e)
        } finally {
            closing=true
        }
    }
    companion object {
        fun open(
            context:Context,
            flagName:String="capture-pcm",
            fileName:String="voyage.awpc"
        ):AudioPrint? {
            if((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)==0)return null
            val flag=File(context.filesDir,flagName)
            if(!flag.isFile || !File(context.filesDir,"capture-audio").isFile)return null
            // One run per explicit arming. A forgotten marker cannot record on a later launch.
            if(!flag.delete())return null
            return AudioPrint(File(context.filesDir,fileName))
        }
    }
}
