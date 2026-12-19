package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test

class DetailLevelTest {
    private fun distant(kind:GameKind,slot:Int,z:Float,size:Float=8f,far:Boolean=false) =
        DetailLevel.distant(GameObject(1,kind,size,slot=slot).apply { this.z=z },far)

    @Test fun cableLengthAndWireGaugeChooseThePhysicalLinks() {
        val c=GameObject(1,CHAIN,.62f).apply { y2=80f; z2=-41f }
        assertEquals("chain",DetailLevel.chain(c))
        assertEquals(101.68f,DetailLevel.chainSpan(DetailLevel.chain(c),c.size,93f),.001f)
        // Rotating it into the view direction must not swap the model.
        c.y2=0f; c.z2=-80f
        assertEquals("chain",DetailLevel.chain(c))
        c.z2=-9f
        assertEquals("chain_loose",DetailLevel.chain(c))
        assertEquals(9f,DetailLevel.chainSpan("chain_loose",c.size,9f),.001f)
        c.size=.25f
        assertEquals("chain_haul",DetailLevel.chain(c))
        assertEquals(14.22f,DetailLevel.chainSpan("chain_haul",c.size,9f),.001f)
        assertEquals(24f,DetailLevel.chainSpan("chain_haul",c.size,28f),.001f)
        assertEquals(64f,DetailLevel.chainSpan("chain_haul",c.size,80f),.001f)
    }

    @Test fun silhouettesKeepBothRangeAndAngleHysteresis() {
        for(kind in listOf(ISLAND,ICE,RUIN,CINDER)) {
            assertFalse(distant(kind,0,-43.9f))
            assertTrue(distant(kind,0,-44f))
            assertTrue(distant(kind,0,-36f,far=true))
            assertFalse(distant(kind,0,-35.9f,far=true))
            assertTrue(distant(kind,0,-50f,12f))
            assertFalse(distant(kind,0,-50f,12.1f))
            assertTrue(distant(kind,0,-50f,15f,true))
            assertFalse(distant(kind,0,-50f,15.1f,true))
        }
        // Peripheral subjects can have a small projected span at shallow Z.
        val offAxis=GameObject(7,ISLAND,6f).apply { x=39f; z=-30f }
        assertTrue(DetailLevel.distant(offAxis,false))
    }

    @Test fun heroAndActiveShipsAreNeverExchangedForScenery() {
        for(kind in listOf(DRAGON,WHALE,SHIP,ARCH,DRONE,JELLY,RAY,ECLIPSE,CORE,ANCHOR))
            assertFalse(distant(kind,0,-900f,far=true))
        assertFalse(distant(SHIP,2,-121f))
        assertFalse(distant(SHIP,3,-69.9f))
        assertFalse(distant(SHIP,3,-71f,18f))
        assertTrue(distant(SHIP,3,-71f))
        assertTrue(distant(JELLY,20,-80f))
        assertFalse(distant(JELLY,19,-80f))
        for(kind in listOf(ICE,RUIN,CINDER)) {
            assertFalse(distant(kind,15,-49f,24f))
            assertTrue(distant(kind,16,-49f,24f))
        }
    }
}
