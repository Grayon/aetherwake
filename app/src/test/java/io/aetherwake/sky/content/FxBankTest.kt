package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import kotlin.math.abs

class FxBankTest {
    @Test fun productionBankIsCompleteAndTheShotsAreOnTheirRails() {
        val names=File("src/main/res/raw").listFiles()!!.map {it.nameWithoutExtension}
            .filter {it.startsWith("fx_") && it!="fx_debris"}.sortedDescending()
        assertEquals(40,names.size)
        val bank=FxBank.load(File("src/main/assets",FxBank.FILE).inputStream(),names)
        fun samples(name:String)=bank[names.indexOf("fx_$name")]
        for(i in 1..8) {
            val label=when(i) { 1->"shot";8->"salvo";else->"salvo$i" }
            val frames=48*(692+(i-1)*36)
            assertEquals(frames*2,samples(label).size)
        }
        assertEquals(48000*2*2,samples("motor").size)
        assertNotEquals(samples("prism").size,samples("lock").size)
        val audio=FxMixer(bank)
        val q=FxQueue()
        val dst=FloatArray(2*480)
        for((i,clip) in bank.withIndex()) {
            q.reset()
            assertTrue(q.play(i,.55f,.55f,3,false,1f)>0)
            q.drain(audio)
            repeat((clip.size+dst.size-1)/dst.size){audio.render(dst,480)}
            assertEquals(names[i],0,audio.active)
            assertTrue(names[i],audio.peak in .005f.. .56f)
            if(names[i] !in listOf("fx_motor","fx_wind","fx_bubbles","fx_rain")) {
                assertTrue(names[i],abs(clip.first().toInt())<16 && abs(clip.last().toInt())<16)
            }
        }
        assertEquals(0,q.overflow)
    }

    @Test fun malformedHeadersAndUnexpectedLabelsFailClosed() {
        val one=byteArrayOf(65,87,70,88,0,0,0,1,0,0,0xbb.toByte(),0x80.toByte(),0,0,0,1,
            1,0,0,0,1,65,1,0,0,-1)
        fun decode(data:ByteArray)=FxBank.load(ByteArrayInputStream(data),listOf("A"))
        assertArrayEquals(shortArrayOf(1,-256),decode(one)[0])
        for(pos in listOf(0,7,10,15,16,20,21)) {
            assertThrows(IllegalArgumentException::class.java) { decode(one.copyOf().also{it[pos]=0}) }
        }
        assertThrows(EOFException::class.java){decode(one.copyOf(one.size-1))}
        assertThrows(IllegalArgumentException::class.java){decode(one+byteArrayOf(0))}
    }

    @Test fun publishAndReuseSlotsWithoutOverwritingPendingCommands() {
        val q=FxQueue()
        val mixer=FxMixer(arrayOf(shortArrayOf(8000,16000)))
        val out=FloatArray(2*480)
        repeat(12) {
            val id=q.play(0,1f,1f,4,true,1f)
            repeat(510) { assertTrue(q.change(id,.25f,.25f,1f)) }
            assertFalse(q.stop(id))
            q.drain(mixer)
            mixer.render(out,480)
            assertEquals(2000f,out[958]*32768,.0001f)
            assertEquals(4000f,out[959]*32768,.0001f)
            assertTrue(q.stop(id))
            q.drain(mixer)
            mixer.render(out,480)
            assertEquals(0,mixer.active)
        }
        assertEquals(12,q.overflow)
    }
}
