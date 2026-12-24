package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AerialLightTest {
    @Test fun fogFallsOffWithAltitudeAndBuildsWithRange() {
        val sample = AerialLight()
        fun fog(z:Float,y:Float):Float {
            sample.sample(0f,y,z,10f,0f,0f,-1f,52f,1)
            return sample.mist
        }
        assertEquals(0f,fog(-4f,0f),0f)
        assertTrue(fog(-53f,0f)>fog(-24f,0f))
        assertTrue(fog(-106f,0f)>fog(-53f,0f))
        assertTrue(fog(-116f,-23f)>fog(-116f,23f))
        assertTrue(fog(-295f,0f)>.85f)
        assertTrue(fog(-30f,0f)<.16f)
        sample.sample(38f,4f,-50f,5f,.6f,0f,-.8f,2f,1)
        assertTrue(sample.forward>.99f)
        sample.sample(-38f,4f,-50f,5f,.6f,0f,-.8f,2f,1)
        assertEquals(0f,sample.forward,0f)
    }

    @Test fun shadowsMoveAcrossTheChannelWithoutAbruptChanges() {
        val air=AerialLight()
        var minLight=2f
        var maxLight=0f
        var prev=0f
        for(i in 0..1440) {
            val t=i/72f
            air.sample(-20f,3f,-37f,19f,.434f,.19f,-.88f,t,1)
            if(i>0)assertTrue(abs(prev-air.exposure)<.008f)
            prev=air.exposure
            minLight=min(minLight,prev)
            maxLight=max(maxLight,prev)
        }
        assertTrue(maxLight-minLight>.10f)
        for(h in 0..8)for(d in 0..500 step 5) {
            air.sample(0f,0f,-d.toFloat(),2f,0f,0f,-1f,824f,h)
            assertTrue(air.mist in 0f..1f && air.exposure in .13f..1.2f && air.forward in 0f..1f)
        }
    }
}
