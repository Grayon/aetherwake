package io.aetherwake.sky.content

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class ScoreStretchTest {
    private val speeds = floatArrayOf(.89f, .94f, .992f, 1.018f, 1.05f)
    private fun tone(hz: Int) = ShortArray(96000) {
        val value = (16000*sin(2*PI*hz*(it/2)/48000)).roundToInt()
        (if (it%2 == 0) value else -value).toShort()
    }

    @Test fun unityIsAnExactStereoAdditionIncludingOffsetsAndWraps() {
        val src = ShortArray(18002) { (it*2871).toShort() }
        val player = ScoreStretch()
        for (loop in listOf(true,false)) {
            player.start(src,17,loop)
            val out = FloatArray(40002) { .125f }
            player.render(out,20000,1f,.5f)
            for (i in out.indices) {
                val at = i+34
                val sample = if (i>=40000 || (!loop && at>=src.size)) 0 else src[at%src.size].toInt()
                assertEquals(.125f+sample/65536f,out[i],0f)
            }
            assertEquals(if (loop) 20017.0 else 9001.0,player.position,0.0)
        }
    }

    @Test fun holdsBassAndTreblePitchEvenWhenStereoSumsToZero() {
        val player = ScoreStretch()
        for (hz in intArrayOf(31,41,440,997)) {
            val src = tone(hz)
            for (speed in speeds) {
                player.start(src,47941,true)
                val y = FloatArray(2*96000)
                player.render(y,96000,speed,1f)
                var first = -1
                var last = -1
                var cycles = 0
                for (i in 1 until 96000) {
                    val x = y[2*i]
                    assertEquals(-x,y[2*i+1],.000001f)
                    if (y[2*i-2]<=0 && x>0) {
                        if (first<0) first=i else cycles++
                        last=i
                    }
                }
                val pitch = 48000.0*cycles/(last-first)
                assertEquals("speed $speed",hz.toDouble(),pitch,hz*.00065)
                assertEquals(47941.0+96000.0*speed,player.position,.00001)
            }
        }
    }

    @Test fun isolatedHitsStaySingleAndOnTime() {
        val source = ShortArray(2*135000)
        val ticks = IntArray(12) { 2015+it*11509 }
        for (frame in ticks) source[2*frame+1]=16384
        for (speed in speeds) {
            val player = ScoreStretch()
            player.start(source,0,false)
            val frames = ceil(135000.0/speed).toInt()
            val out = FloatArray((frames+256)*2)
            player.render(out,frames+256,speed,1f)
            var hits = 0
            for (i in out.indices) if (out[i]!=0f) {
                assertEquals(1,i%2)
                assertEquals(.5f,out[i],0f)
                assertTrue(abs((i/2)*speed-ticks[hits]) < 1440f)
                hits++
            }
            assertEquals(ticks.size,hits)
            assertEquals(135000.0,player.position,0.0)
        }
    }

    @Test fun variableSpeedAndGainIgnoreCallbackSubdivision() {
        val src = tone(220)
        fun take(block: Int): FloatArray {
            val player = ScoreStretch()
            val output = FloatArray(2*80000)
            val part = FloatArray(2*block)
            player.start(src,42000,true)
            var offset = 0
            var clock = 42000.0
            repeat(16) {
                val speed = speeds[it%speeds.size]
                val gain = if (it%2==0) .8f else .19f
                var left = 5000
                clock += left.toDouble()*speed
                while (left>0) {
                    val n = minOf(left,block)
                    part.fill(0f)
                    player.render(part,n,speed,gain)
                    part.copyInto(output,offset,0,n*2)
                    offset += n*2
                    left -= n
                }
            }
            assertEquals(clock,player.position,.00001)
            return output
        }
        assertArrayEquals(take(5000),take(137),0f)
    }

    @Test fun gainRampsOnceEvenWhenRepeatedAndStartClearsPendingOverlap() {
        val player = ScoreStretch()
        player.start(tone(440),0,true)
        player.render(FloatArray(3200),1600,.89f,1f)
        player.start(shortArrayOf(8192,-8192),0,true)
        player.render(FloatArray(0),0,1f,0f)
        repeat(6) { block ->
            val y = FloatArray(192)
            player.render(y,96,1f,1f)
            for (i in 0 until 96) {
                val expected = .25f*minOf(480,block*96+i+1)/480
                assertEquals(expected,y[2*i],.00001f)
                assertEquals(-expected,y[2*i+1],.00001f)
            }
        }
    }

    @Test fun endOffTheOriginalZeroCrossingRampsToSilence() {
        val player = ScoreStretch()
        val pcm = ShortArray(110000) { 8192 }
        for (speed in speeds) {
            player.start(pcm,371,false)
            val y = FloatArray(140000)
            player.render(y,70000,speed,1f)
            assertEquals(55000.0,player.position,0.0)
            assertEquals(.25f,y[0],0f)
            assertEquals(0f,y.last(),0f)
            for (i in 2 until y.size step 2) assertTrue(abs(y[i]-y[i-2]) < .003f)
        }
    }

    @Test fun longLoopCrossesSignedFrameLimitWithoutWrappingItsClock() {
        val player = ScoreStretch()
        val pcm = ShortArray(9600)
        val chunk = FloatArray(960)
        var clock = (Int.MAX_VALUE-1000).toDouble()
        player.start(pcm,clock.toInt(),true)
        repeat(6000) {
            val speed = speeds[(it/31)%speeds.size]
            player.render(chunk,480,speed,.8f)
            clock += 480.0*speed
        }
        assertEquals(clock,player.position,.002)
        assertArrayEquals(FloatArray(960),chunk,0f)
    }
}
