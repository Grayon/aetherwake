package io.aetherwake.sky.content

import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GamePhase
import io.aetherwake.sky.GameObject
import org.junit.Assert.*
import org.junit.Test

class FlightMixTest {
    private val controls=FlightMix()
    private fun step(dt:Float,sea:Float=0f,menu:Boolean=false) {
        controls.step(dt,26f,1f,1f,sea,menu)
    }

    @Test fun harbourRecedesAtTakeoffAndNeverReturnsOnTheDebrief() {
        assertTrue(controls.pier(0f,GamePhase.TITLE)>0f)
        val deck=controls.pier(0f,GamePhase.DAWN)
        assertEquals(deck,controls.pier(23.5f,GamePhase.DAWN),0f)
        assertEquals(deck/2,controls.pier(25f,GamePhase.DAWN),.0001f)
        assertEquals(0f,controls.pier(26.5f,GamePhase.DAWN),0f)
        assertEquals(0f,controls.pier(0f,GamePhase.LOST),0f)
    }

    @Test fun whaleAndHullShareHeadroomWithoutExtendingTheBlastDip() {
        controls.whaleCall()
        repeat(30){step(1f/60)}
        assertEquals(.17f,controls.dip,.001f)
        controls.accent(.32f)
        repeat(10){step(1f/60)}
        assertTrue(controls.dip in .29f.. .32f)
        repeat(60){step(1f/60)}
        assertEquals(.17f,controls.dip,.001f)
        repeat(120){step(1f/60)}
        assertEquals(0f,controls.dip,0f)
        controls.whaleCall()
        controls.reset()
        step(1f/60)
        assertEquals(0f,controls.dip,0f)
    }

    @Test fun noWindInPortAndTheSurfaceTransitionIsContinuous() {
        for(hz in listOf(24,30,60,72,90,120)) {
            controls.reset()
            val dt=1f/hz
            repeat(hz){step(dt,menu=true)}
            assertEquals(0f,controls.wind,0f)
            assertEquals(0f,controls.rain,0f)
            repeat(2*hz){step(dt)}
            val air=controls.wind
            assertEquals(.284f,air,.001f)
            assertEquals(.349f,controls.rain,.001f)
            step(dt,1f)
            assertTrue(controls.wind<air && controls.wind>air*.77f)
            repeat(2*hz){step(dt,1f)}
            assertEquals(.218f,controls.bubbles,.001f)
            assertEquals(air*.09f,controls.wind,.001f)
            repeat(2*hz){step(dt,menu=true)}
            assertEquals(0f,controls.rain,0f)
            assertEquals(0f,controls.bubbles,0f)
        }
    }

    @Test fun aStalledFrameDoesNotMuteTheScoreOrAddSimultaneousDepths() {
        controls.accent(.32f)
        controls.accent(.19f)
        var top=0f
        for(t in 0..64) {
            val before=controls.dip
            step(if(t%3==0).2f else .018f)
            assertTrue(controls.dip-before in -.06001f.. .07501f)
            top=maxOf(top,controls.dip)
        }
        assertTrue(top in .27f.. .32f)
        assertEquals(0f,controls.dip,0f)
    }

    @Test fun onlyTheMostUrgentLiveMotorCrossesTheStereoField() {
        val rocket=GameObject(1,GameKind.MISSILE,1f,1)
        val calf=GameObject(2,GameKind.MISSILE,1f,1)
        calf.escortThreat=true
        rocket.age=2.55f
        rocket.place(25f,0f,-11f)
        calf.age=3.64f
        calf.place(-25f,0f,-11f)
        fun frame() {
            controls.beginPass()
            controls.observe(calf)
            controls.observe(rocket)
            step(1f/72)
        }
        repeat(45){frame()}
        val fast=controls.motorRate
        assertTrue(fast>1.1f && controls.motorRight>2*controls.motorLeft)
        rocket.hp=0
        repeat(45){frame()}
        assertTrue(controls.motorRate<fast && controls.motorLeft>2*controls.motorRight)
        calf.expired=true
        repeat(15){frame()}
        assertEquals(0f,controls.motorLeft,0f)
        assertEquals(0f,controls.motorRight,0f)
        rocket.hp=1
        rocket.age=3f
        frame()
        assertEquals(0f,controls.motorRight,0f)
    }

    @Test fun localImpactBudgetRestartsAtCheckpoints() {
        repeat(2) {
            assertTrue(controls.hit(321f))
            assertTrue(controls.crack(321f))
            assertFalse(controls.hit(321.04f))
            assertFalse(controls.crack(321.06f))
            assertTrue(controls.hit(321.06f))
            assertTrue(controls.crack(321.08f))
            controls.reset()
        }
    }
}
