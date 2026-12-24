package io.aetherwake.sky.content

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HrtfTest {
    private val table=Hrtf.load(File("src/main/assets",Hrtf.FILE).inputStream())
    private val head=ListeningPoint()
    private fun impulse(bin:Int):FloatArray {
        val emitter=table.create()
        emitter.start(bin)
        val source=FloatArray(160)
        val out=FloatArray(160)
        source[0]=1f
        source[1]=1f
        emitter.mix(source,out,80)
        return out
    }

    @Test fun lateralArrivalMirrorsAndThereIsNoFalseBassBoost() {
        val right=impulse(head.direction(5f,0f,0f))
        val left=impulse(head.direction(-5f,0f,0f))
        fun onset(channel:Int)=(0..79).first{abs(right[2*it+channel])>.001f}
        assertTrue(onset(0)-onset(1) in 28..36)
        for(i in 0..159)assertEquals(left[i],right[i xor 1],0f)
        for(y in -9..9)for(x in -18..18) {
            val az=PI*x/18
            val alt=PI*y/18
            val h=impulse(head.direction((cos(alt)*sin(az)).toFloat(),sin(alt).toFloat(),
                (-cos(alt)*cos(az)).toFloat()))
            for(ear in 0..1) {
                var amplitude=0f
                for(i in 0..79)amplitude+=h[2*i+ear]
                assertEquals(1f,amplitude,.00001f)
            }
        }
    }

    @Test fun worldEmitterStaysPutForHeadYawRollPitchAndTranslation() {
        val s=sqrt(.5f)
        val front=head.direction(0f,0f,-2f)
        val right=head.direction(1f,0f,0f)
        val back=head.direction(0f,0f,1f)
        val above=head.direction(0f,1f,0f)
        val below=head.direction(0f,-1f,0f)
        assertFalse(impulse(front).contentEquals(impulse(back)))
        assertFalse(impulse(above).contentEquals(impulse(below)))
        head.move(0f,0f,0f,0f,s,0f,s)
        assertEquals(right,head.direction(0f,0f,-2f))
        head.move(2f,1f,-1f,0f,-s,0f,s)
        assertEquals(front,head.direction(4f,1f,-1f))
        head.move(0f,0f,0f,s,0f,0f,s)
        assertEquals(front,head.direction(0f,2f,0f))
        head.move(0f,0f,0f,0f,0f,s,s)
        assertEquals(right,head.direction(0f,2f,0f))
        assertTrue(head.level(1f,0f,0f)>head.level(100f,0f,0f))
    }

    @Test fun changingFocusWhileASubToneIsHeldHasNoGainStep() {
        val emitter=table.create()
        emitter.start(head.direction(.1f,0f,-1f))
        val input=FloatArray(960){.32f}
        val out=FloatArray(960)
        emitter.mix(input,out,480)
        for(side in listOf(-1f,1f,-1f,1f)) {
            emitter.move(head.direction(side,0f,.5f))
            out.fill(0f)
            emitter.mix(input,out,480)
            assertTrue(out.all{abs(it-.32f)<.0001f})
        }
    }

    @Test fun scoreAvoidsCorrectingNormalJitterAndNeverJumpsAfterAStall() {
        val clock=ScoreClock()
        repeat(200){assertEquals(1f,clock.rate(.04f*cos(it.toFloat())),.00001f)}
        var ahead=.72f
        var previous=1f
        repeat(3500) {
            val speed=clock.rate(-ahead)
            assertTrue(speed in .9299f..1.0001f)
            assertTrue(abs(speed-previous)<.0025f)
            ahead+=(speed-1f)*.01f
            previous=speed
        }
        assertTrue(ahead in 0f.. .082f)
        repeat(500){clock.rate(0f)}
        assertEquals(1f,clock.rate(0f),.00001f)
        repeat(200){assertTrue(clock.rate(3f) in 1f..1.01801f)}
    }
}
