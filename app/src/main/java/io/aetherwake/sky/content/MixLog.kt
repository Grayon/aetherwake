package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock.elapsedRealtimeNanos
import android.util.Log
import io.aetherwake.sky.Game
import io.aetherwake.sky.GamePhase
import java.io.BufferedWriter
import java.io.File
import java.io.IOException

/**
 * Reconstruct the soundtrack of an emulator take when screenrecord provides video only.
 * Only a debuggable build with the opt-in file can write the log. No microphone, headset
 * data, player input or device identifiers are read. Times share the screen recorder clock.
 */
internal class MixLog(private val output:BufferedWriter,private val clock:()->Long=::elapsedRealtimeNanos) {
    private var lastNs=0L
    private var lastTime=0f
    private var step=0
    private var ended=true
    private var failed=false

    private fun write(line:String,flush:Boolean=false) {
        if(failed)return
        try {
            output.append(line).append('\n')
            if(flush || step++%32==0) output.flush()
        } catch(e:IOException) {
            failed=true
            Log.w("Aetherwake","Capture log stopped",e)
        }
    }
    fun play(name:String,left:Float,right:Float,rate:Float) {
        write("P ${clock()} $name $left $right $rate")
    }
    fun start(ns:Long,section:Int,offset:Float,fade:Float) {
        write("S $ns $section $offset $fade")
    }
    fun motor(id:Int,left:Float,right:Float,rate:Float) {
        write("V ${clock()} $id $left $right $rate")
    }
    fun level(g:Game,gain:Float,wind:Float,rain:Float,sea:Float,pier:Float=0f) {
        val time=if(g.phase==GamePhase.TITLE)-1f else g.time
        val now=clock()
        if(!g.menu && ended) {
            write("B $now $time",true)
            ended=false
        }
        write("M $now $time $gain $wind $rain $sea $pier")
        lastNs=now
        lastTime=time
        if(g.menu)finishTake()
    }

    // Selecting another chapter or repeating an excerpt can move game time
    // in either direction without ever visiting the title screen. End at the
    // last audible frame, excluding time spent waiting on the pause panel.
    fun finishTake(pauseAt:Float?=null) {
        if(ended)return
        if(pauseAt!=null && pauseAt>lastTime) {
            lastNs=clock()
            lastTime=pauseAt
            write("M $lastNs $lastTime 0 0 0 0 0")
        }
        write("E $lastNs $lastTime",true)
        ended=true
    }
    fun close() {
        try {output.close()} catch(e:IOException) {Log.w("Aetherwake","Could not close capture log",e)}
    }
    companion object {
        fun open(context:Context):MixLog? {
            if((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)==0)return null
            if(!File(context.filesDir,"capture-audio").isFile)return null
            return try {
                MixLog(File(context.filesDir,"voyage.tsv").bufferedWriter())
            } catch(e:IOException) {
                Log.w("Aetherwake","Could not start capture log",e)
                null
            }
        }
    }
}
