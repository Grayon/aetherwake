package io.aetherwake.sky.content

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The bank is ordered by label, never by Android's generated resource IDs. */
internal object FxBank {
    const val HZ=48_000
    const val FILE="audio/flight.awfx"

    fun load(input:InputStream,names:List<String>):Array<ShortArray> =
        DataInputStream(input.buffered()).use { data ->
            require(data.readInt()==0x41574658 && data.readInt()==1)
            require(data.readInt()==HZ && data.readInt()==names.size)
            val bytes=ByteArray(32768)
            val words=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val result=Array(names.size){ShortArray(0)}
            repeat(names.size) {
                val length=data.readUnsignedByte()
                val frames=data.readInt()
                require(length in 1..64 && frames in 1..HZ*6)
                data.readFully(bytes,0,length)
                val name=String(bytes,0,length,Charsets.US_ASCII)
                val index=names.indexOf(name)
                require(index>=0 && result[index].isEmpty()){"Unexpected bank item $name"}
                val pcm=ShortArray(2*frames)
                var offset=0
                while(offset<pcm.size) {
                    val count=minOf(pcm.size-offset,words.capacity())
                    data.readFully(bytes,0,2*count)
                    words.position(0)
                    words.get(pcm,offset,count)
                    offset+=count
                }
                result[index]=pcm
            }
            require(data.read()==-1)
            result
        }
}

/** Producer: FlightAudio on the Stage thread. Consumer: the device audio
 * writer. Publish whole commands, never a mutable Game or scene object. */
internal class FxQueue {
    private class Item {
        var id=0
        var sample=0
        var left=0f
        var right=0f
        var priority=0
        var loop=false
        var rate=0f
        var direction=0
    }
    private val ring=Array(512){Item()}
    @Volatile private var read=0
    @Volatile private var write=0
    var overflow=0
        private set
    private var ticket=0
    // Producer-owned. A pending reset supersedes all earlier stops. Keep new
    // voices behind the barrier until the consumer can receive it in order.
    private val stops=linkedSetOf<Int>()
    private var resetting=false

    private fun post(id:Int,sample:Int,l:Float=0f,r:Float=0f,rate:Float=1f,
                     priority:Int=0,loop:Boolean=false,direction:Int=0):Boolean {
        val next=(write+1) and ring.lastIndex
        if(next==read){overflow++;return false}
        val m=ring[write]
        m.sample=sample;m.id=id;m.left=l;m.right=r
        m.priority=priority;m.loop=loop;m.rate=rate;m.direction=direction
        write=next
        return true
    }
    fun play(sample:Int,left:Float,right:Float,priority:Int,loop:Boolean,rate:Float,direction:Int=0):Int {
        if(sample<0 || resetting || stops.isNotEmpty())return 0
        ticket=if(ticket==Int.MAX_VALUE)1 else ticket+1
        return if(post(ticket,sample,left,right,rate,priority,loop,direction))ticket else 0
    }
    fun change(id:Int,l:Float,r:Float,rate:Float,direction:Int=0)=
        !resetting && stops.isEmpty() && post(id,-1,l,r,rate,direction=direction)

    fun stop(id:Int):Boolean {
        if(id<=0)return true
        if(resetting)return false
        val accepted=post(id,-2)
        if(accepted)stops.remove(id) else stops.add(id)
        return accepted
    }

    fun reset():Boolean {
        stops.clear()
        resetting=!post(0,-3)
        return !resetting
    }

    fun retryPending():Boolean {
        if(resetting)return reset()
        if(stops.isEmpty())return true
        val pending=stops.iterator()
        while(pending.hasNext()) {
            if(!post(pending.next(),-2))return false
            pending.remove()
        }
        return true
    }

    fun drain(mixer:FxMixer) {
        val end=write
        while(read!=end) {
            val m=ring[read]
            when(m.sample) {
                -1 -> mixer.change(m.id,m.left,m.right,m.rate,m.direction)
                -2 -> mixer.stop(m.id)
                -3 -> mixer.reset()
                else -> mixer.play(m.id,m.sample,m.left,m.right,m.priority,m.loop,m.rate,m.direction)
            }
            read=(read+1) and ring.lastIndex
        }
    }
}
