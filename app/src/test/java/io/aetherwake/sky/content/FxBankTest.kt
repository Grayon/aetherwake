package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs

class FxBankTest {
    @Test fun productionBankIsCompleteAndTheShotsAreOnTheirRails() {
        val names=File("src/main/res/raw").listFiles()!!.map {it.nameWithoutExtension}
            .filter {it.startsWith("fx_") && it!="fx_debris"}.sortedDescending()
        assertEquals(50,names.size)
        assertEquals(FlightFx.entries.map { "fx_"+it.name.lowercase() }.sortedDescending(),names)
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
            if(names[i] !in listOf("fx_motor","fx_wind","fx_bubbles","fx_rain","fx_harbour")) {
                assertTrue(names[i],abs(clip.first().toInt())<16 && abs(clip.last().toInt())<16)
            } else {
                for(ch in 0..1) {
                    val jump=abs(clip[ch]-clip[clip.size-2+ch])
                    val changes=IntArray(clip.size/2-1) { j->abs(clip[2*j+ch]-clip[2*j+ch+2]) }
                    changes.sort()
                    assertTrue(names[i],jump<=changes[changes.size*998/1000])
                }
            }
        }
        assertEquals(0,q.overflow)
    }

    @Test fun originalAcquisitionLaunchAndWhaleSprayAreSampleExact() {
        val names=FlightFx.entries.map { "fx_"+it.name.lowercase() }
        val bank=FxBank.load(File("src/main/assets",FxBank.FILE).inputStream(),names)
        val original=listOf("breath","fan","kun_spray","lock","prism","salvo",
            "salvo2","salvo3","salvo4","salvo5","salvo6","salvo7","shot")
        val digest=MessageDigest.getInstance("SHA-256")
        for(label in original) {
            val clip=bank[names.indexOf("fx_$label")]
            val bytes=ByteBuffer.allocate(clip.size*2).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asShortBuffer().put(clip)
            digest.update(bytes.array())
        }
        // Original flight.awfx (ea3fa20), just the 13 interleaved PCM16 clips.
        assertEquals("ae7e4ad2e524ec51283d70a12897caaeadc3bb7e388598ef9712ddaac7a89799",
            digest.digest().joinToString("") { "%02x".format(it) })
    }

    @Test fun alternateTakesAreIndependentAndRestartOnTheSameAttack() {
        val takes=FlightTakes()
        val family=listOf(FlightFx.BURST,FlightFx.EMBER,FlightFx.FLECK,FlightFx.WING)
        val names=FlightFx.entries.map { "fx_"+it.name.lowercase() }
        val bank=FxBank.load(File("src/main/assets",FxBank.FILE).inputStream(),names)
        for(base in family) {
            val first=takes.next(base)
            val second=takes.next(base)
            assertEquals(base,first)
            assertNotEquals(first,second)
            assertEquals(bank[first.ordinal].size,bank[second.ordinal].size)
            assertFalse(bank[first.ordinal].contentEquals(bank[second.ordinal]))
        }
        assertEquals(FlightFx.WING_LIFT,takes.next(FlightFx.WING))
        takes.reset()
        assertEquals(family,family.map(takes::next))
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
