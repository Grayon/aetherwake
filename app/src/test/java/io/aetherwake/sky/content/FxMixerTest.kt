package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.ceil

class FxMixerTest {
    private val ramp=shortArrayOf(0,0, 4096,-2048, 8192,-4096, 12288,-6144)
    private val constant=ShortArray(4096) { 8192 }
    private fun FxMixer.read(n:Int)=FloatArray(n*2){1f}.also{render(it,n)}

    @Test fun interpolatesStereoAtHalfToDoubleSpeedAndStopsAtEnd() {
        for(speed in listOf(.5f,.97f,1f,1.25f,1.5f,2f)) {
            val mixer=FxMixer(arrayOf(ramp))
            mixer.play(1,0,.5f,1f,2,false,speed)
            val n=ceil(4.0/speed).toInt()
            val out=mixer.read(n)
            for(i in 0 until n) {
                val sample=(speed*i).coerceAtMost(3f)/16f
                assertEquals(sample,out[2*i],.000001f)
                assertEquals(-sample,out[2*i+1],.000001f)
            }
            assertEquals(0,mixer.active)
            assertArrayEquals(FloatArray(12),mixer.read(6),0f)
        }
    }

    @Test fun loopInterpolatesAcrossSeamIncludingSingleFrameAndShortBuffers() {
        val mixer=FxMixer(arrayOf(ramp,shortArrayOf(4096,-4096)))
        mixer.play(1,0,1f,0f,4,true,.5f)
        mixer.play(2,1,0f,1f,4,true,2f)
        val out=FloatArray(22){1f}
        mixer.render(out,0)
        assertEquals(1f,out[0],0f)
        mixer.render(out,10)
        assertEquals(.1875f,out[14],0f) // halfway between final frame and frame zero
        assertEquals(0f,out[16],0f)
        assertEquals(.0625f,out[18],0f)
        for(i in 0..9)assertEquals(-.125f,out[2*i+1],0f)
        assertEquals(1f,out[20],0f)
    }

    @Test fun gainChangeAndStopDoNotRestartWhenControlPacketsRepeat() {
        val mixer=FxMixer(arrayOf(constant))
        mixer.play(1,0,1f,0f,4,true,1f)
        mixer.change(1,0f,1f,1f)
        val first=mixer.read(192)
        mixer.change(1,0f,1f,1f)
        val second=mixer.read(193)
        assertEquals(.25f,first[0],0f)
        assertEquals(.125f,second[0],.00001f)
        assertEquals(.125f,second[1],.00001f)
        assertEquals(0f,second[384],0f)
        assertEquals(.25f,second[385],0f)
        mixer.stop(1)
        assertEquals(.25f,mixer.read(48)[1],0f)
        mixer.stop(1)
        mixer.change(1,1f,1f,2f)
        assertEquals(.125f,mixer.read(48)[1],.00001f)
        assertEquals(0,mixer.active)
        assertArrayEquals(FloatArray(4),mixer.read(2),0f)
    }

    @Test fun pitchBendIntegratesRateWithoutLosingSubframePhaseAtUnity() {
        val mixer=FxMixer(arrayOf(ShortArray(4096){(it/2).toShort()}))
        mixer.play(1,0,1f,1f,4,true,.5f)
        mixer.change(1,1f,1f,1f)
        val out=mixer.read(384)
        for(i in 0 until 384) {
            val phase=i*.5f+i*(i-1)/1536f
            assertEquals(phase,out[2*i]*32768,.0001f)
        }
        assertEquals(287.75f,mixer.read(1)[0]*32768,.0001f)
        mixer.change(1,1f,1f,2f)
        mixer.read(384)
        assertEquals(864.25f,mixer.read(1)[0]*32768,.0001f)
    }

    @Test fun subdivisionAndMutedAdvanceLeaveTheLoopAtTheSamePosition() {
        fun run(parts:IntArray,muted:Boolean):FloatArray {
            val mixer=FxMixer(arrayOf(ramp))
            mixer.play(1,0,if(muted)0f else 1f,0f,4,true,1.13f)
            mixer.read(1087)
            mixer.change(1,1f,1f,.77f)
            for(n in parts)mixer.read(n)
            return mixer.read(64)
        }
        val full=run(intArrayOf(500),false)
        assertArrayEquals(full,run(intArrayOf(19,127,238,116),false),0f)
        assertArrayEquals(full,run(intArrayOf(385,115),true),0f)
    }

    @Test fun protectsLoopsAndHigherPriorityThenFadesTheOldestTie() {
        val mixer=FxMixer(arrayOf(constant))
        mixer.play(1,0,1f,0f,1,true,1f)
        mixer.play(2,0,.25f,0f,3,false,1f)
        mixer.play(3,0,0f,1f,2,false,1f)
        for(i in 4..24)mixer.play(i,0,0f,0f,2,false,1f)
        assertArrayEquals(floatArrayOf(.3125f,.25f),mixer.read(1),0f)
        mixer.play(25,0,1f,1f,1,false,1f) // rejected
        mixer.play(26,0,.5f,0f,2,false,1f) // steals voice 3
        assertEquals(24,mixer.active)
        assertEquals(24,mixer.peakVoices)
        assertEquals(2,mixer.dropped)
        val a=mixer.read(48)
        assertEquals(.4375f,a[0],0f)
        assertEquals(.25f,a[1],0f)
        assertEquals(.125f,mixer.read(48)[1],.00001f)
        assertArrayEquals(floatArrayOf(.4375f,0f),mixer.read(1),0f)
        mixer.play(27,0,1f,0f,3,false,1f)
        mixer.reset()
        assertEquals(0,mixer.active)
        assertEquals(0,mixer.peakVoices)
        assertEquals(0,mixer.dropped)
        assertEquals(0f,mixer.peak,0f)
        assertArrayEquals(FloatArray(16),mixer.read(8),0f)
    }

    @Test fun stoppingBeforeFirstRenderAndResettingWithAPendingTailAreSilent() {
        val mixer=FxMixer(arrayOf(constant))
        mixer.play(1,0,.75f,.75f,4,true,1f)
        mixer.stop(1)
        assertEquals(0,mixer.active)
        assertArrayEquals(FloatArray(12),mixer.read(6),0f)
        mixer.play(2,0,.75f,.75f,1,false,1f)
        for(i in 3..25)mixer.play(i,0,0f,0f,4,true,1f)
        mixer.read(4)
        mixer.play(26,0,0f,0f,2,false,1f)
        assertTrue(mixer.read(8)[0]>0f)
        mixer.reset()
        assertArrayEquals(FloatArray(256),mixer.read(128),0f)
    }

    @Test fun transparentBelowKneeThenLinkedLimitingRetainsImageAndPrelimitPeak() {
        val mixer=FxMixer(arrayOf(constant))
        for(i in 1..3)mixer.play(i,0,1f,.25f,4,true,1f)
        assertArrayEquals(floatArrayOf(.75f,.1875f),mixer.read(1),0f)
        for(i in 4..24)mixer.play(i,0,1f,.25f,4,true,1f)
        mixer.play(25,0,0f,0f,99,false,1f)
        val out=mixer.read(2)
        assertEquals(1,mixer.dropped)
        assertEquals(6f,mixer.peak,0f)
        assertTrue(out[0]>.79f && out[0]<1f)
        assertEquals(out[0]*.25f,out[1],.000001f)
    }

    private fun filters()=Hrtf.load(File("src/main/assets",Hrtf.FILE).inputStream())

    @Test fun addScoreBeforeMeasuringAndLimitingTheFinalBus() {
        val mixer=FxMixer(arrayOf(constant))
        repeat(5){mixer.play(it+1,0,1f,.5f,2,true,1f)}
        val dst=FloatArray(6){-1f}
        mixer.sum(dst,2)
        assertArrayEquals(floatArrayOf(1.25f,.625f,1.25f,.625f,-1f,-1f),dst,0f)
        assertEquals(0f,mixer.peak,0f)
        dst[0]+=.25f
        dst[1]+=.125f
        mixer.limit(dst,2)
        assertEquals(1.5f,mixer.peak,0f)
        assertTrue(dst[0] in .79f.. .975f)
        assertEquals(dst[0]*.5f,dst[1],.000001f)
        assertEquals(-1f,dst[4],0f)
    }

    @Test fun directionZeroStaysBitExactEvenWithFiltersAndLargeBuffers() {
        val sources=arrayOf(constant,ramp)
        val plain=FxMixer(sources)
        val spatial=FxMixer(sources,filters())
        for(m in listOf(plain,spatial)) {
            m.play(1,0,.75f,.64f,1,false,1f)
            m.play(2,1,.82f,.57f,2,true,1.18f)
            m.change(2,.48f,.25f,.87f)
        }
        assertArrayEquals(plain.read(4173),spatial.read(4173),0f)
    }

    @Test fun queueMovesBearingWithoutChangingLevelAndKeepsOtherVoicesDry() {
        val source=ShortArray(2*97){if(it<2)8192 else 0}
        val table=filters()
        val ref=table.create()
        val mixer=FxMixer(arrayOf(source,constant),table)
        val queue=FxQueue()
        val left=Hrtf.direction(-1f,0f,0f)
        val right=Hrtf.direction(1f,0f,0f)
        val id=queue.play(0,1f,1f,3,true,1f,left)
        queue.play(1,.125f,.125f,3,true,1f)
        queue.play(1,0f,0f,3,true,1f,right) // must not inherit dry samples
        queue.drain(mixer)
        val dry=FxMixer(arrayOf(source))
        dry.play(1,0,1f,1f,3,true,1f)
        ref.start(left)
        for(frames in intArrayOf(311,1117)) {
            if(frames==1117) {
                assertTrue(queue.change(id,1f,1f,1f,right))
                queue.drain(mixer)
                ref.move(right)
            }
            val expected=FloatArray(frames*2){.03125f}
            ref.mix(dry.read(frames),expected,frames)
            assertArrayEquals(expected,mixer.read(frames),.000001f)
        }
    }

    @Test fun spatialStopAndStealBothRetainTheReleaseAndDelayedEar() {
        val table=filters()
        val bearing=Hrtf.direction(1f,0f,0f)
        val ref=table.create()
        ref.start(bearing)
        val dry=FxMixer(arrayOf(constant))
        dry.play(1,0,.5f,.5f,1,true,1f)
        ref.mix(dry.read(90),FloatArray(180),90)
        dry.stop(1)
        val expected=FloatArray(400)
        ref.mix(dry.read(200),expected,200)
        assertTrue(expected[202]>0f)
        for(steal in listOf(false,true)) {
            val mixer=FxMixer(arrayOf(constant),table)
            mixer.play(1,0,.5f,.5f,1,!steal,1f,bearing)
            if(steal)for(i in 2..24)mixer.play(i,0,0f,0f,2,true,1f)
            mixer.read(90)
            if(steal)mixer.play(25,0,0f,0f,2,false,1f,bearing) else mixer.stop(1)
            val actual=mixer.read(35)+mixer.read(64)+mixer.read(101)
            assertArrayEquals(expected,actual,0f)
            if(!steal)assertEquals(0,mixer.active)
        }
    }
}
