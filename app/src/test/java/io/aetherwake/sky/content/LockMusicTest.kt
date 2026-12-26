package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.log2
import kotlin.math.log10

class LockMusicTest {
    private val music = LockMusic()
    private fun pitch(note:LockMusic.Note, base:Int=77) = base+12*log2(note.rate)

    @Test fun pressureIsOnTheOuterWingOnlyWhenEnteringATurn() {
        for(hz in listOf(24,60,72,90)) {
            val f=CreatureFoley()
            val turns=ArrayList<Float>()
            repeat(9*hz) { n->
                val t=n.toFloat()/hz
                val command=when(t.toInt()) {1,2,6->.76f;4,5,8->-.91f;else->0f}
                val v=f.carve(61+t,command)
                if(v!=0f)turns.add(v)
            }
            assertEquals(4,turns.size)
            assertTrue(turns[0]>0&&turns[1]<0&&turns[2]>0&&turns[3]<0)
            repeat(5*hz){n->
                assertEquals(0f,f.carve(1347f+n.toFloat()/hz,if(n<hz)0f else 1f),0f)
            }
        }
    }

    @Test fun repliesLeaveSpaceForALiveCallAndBeatsTrackTheBank() {
        val animals=CreatureFoley()
        val low=animals.voice(602f,false)
        assertTrue(low in .88f.. .995f)
        assertEquals(0f,animals.voice(602.349f,true),0f)
        assertTrue(animals.voice(604.1f,true)>low)
        animals.reset()
        assertEquals(low,animals.voice(602f,false),.00001f)
        val rates=(0..50).map { animals.beat(it*1.5f,.7f,.1f,.3f) }
        assertTrue(rates.all { it in .80f..1.18f } && rates.toSet().size>49)
        assertTrue(animals.beat(10f,.6f,1f,0f)<animals.beat(10f,.6f,0f,.91f))
    }

    @Test fun twentyCuesStayInTuneAndInRange() {
        val starts=floatArrayOf(0f,42f,155f,200f,290f,390f,470f,553f,645f,780f,
            997f,1095f,1200f,1310f,1420f,1550f,1660f,1770f,1880f,2030f)
        assertArrayEquals(starts,LockMusic.starts(),0f)
        val roots=intArrayOf(47,50,47,47,50,52,47,50,50,50,50,55,52,50,55,48,50,50,52,50)
        for((i,t) in starts.withIndex()) {
            music.lock(t,1)
            assertEquals(roots[i].toFloat(),pitch(music.release(t,8),50),.001f)
        }
        for(i in 0..4200) {
            val t=i*.5f
            val notes=(1..8).map { music.lock(t,it) }
            assertTrue(notes.dropLast(1).all { it.sound==LockMusic.Sound.PRISM })
            assertEquals(LockMusic.Sound.FULL,notes.last().sound)
            assertTrue(notes.last().rate>notes.first().rate)
            assertTrue(notes.zipWithNext().all { (a,b)->a.rate!=b.rate })
            for(n in notes+music.release(t,8)) {
                assertTrue(n.level in 0.1f..0.6f && n.rate in .5f..2f)
                assertEquals(Math.round(pitch(n)).toFloat(),pitch(n),.001f)
                assertTrue(n.priority>music.hit().priority)
            }
        }
    }

    @Test fun playerSetsRhythmAndAnOngoingVolleyKeepsItsKey() {
        assertEquals(69f,pitch(music.lock(42f,1)),.001f)
        assertEquals(74f,pitch(music.lock(42f,2)),.001f)
        assertEquals(76f,pitch(music.lock(42f,3)),.001f)
        assertEquals(71f,pitch(music.lock(215.93f,1)),.001f)
        assertEquals(78f,pitch(music.lock(216.14f,2)),.001f)
        assertEquals(47f,pitch(music.release(216.14f,2),50),.001f)
        assertEquals(69f,pitch(music.lock(216.2f,1)),.001f)
        assertEquals(50f,pitch(music.release(216.3f,2),50),.001f)
        assertEquals(71f,pitch(music.lock(155f,1)),.001f)
    }

    @Test fun keyChangesFollowTheOrchestration() {
        fun pitches(at:Float)=(1..3).map { Math.round(pitch(music.lock(at,it))) }
        assertEquals(listOf(66,71,73),pitches(116f))
        assertEquals(listOf(71,76,78),pitches(825f))
        assertEquals(listOf(76,74,69),pitches(997f))
        assertEquals(listOf(72,75,77),pitches(1474f))
        assertEquals(listOf(69,74,77),pitches(1952f))
        assertEquals(listOf(71,76,79),pitches(1981f))
    }

    @Test fun onlyEnemyHitsAndRupturesReceiveTheTwoDecibelLift() {
        fun checkGain(note:LockMusic.Note, previous:Float) {
            assertEquals(2f,20f*log10(note.level/previous),.00001f)
        }
        repeat(4) { checkGain(music.hit(),.24f) }
        checkGain(music.rupture(100f),.69f)
        repeat(4) { checkGain(music.rupture(100.2f+.2f*it),.40f) }
        assertEquals(.36f,music.lock(100f,1).level,0f)
        assertEquals(.48f,music.lock(100f,8).level,0f)
        assertEquals(.382f,music.release(100f,8).level,.000001f)
    }

    @Test fun shortBreaksShareOneLongTailAndResetRestoresAttack() {
        val hit=music.hit()
        assertEquals(LockMusic.Sound.BURST,music.rupture(841f).sound)
        assertEquals(LockMusic.Sound.EMBER,music.rupture(841f).sound)
        assertEquals(LockMusic.Sound.EMBER,music.rupture(842f).sound)
        assertEquals(LockMusic.Sound.EMBER,music.rupture(843f).sound)
        assertEquals(LockMusic.Sound.BURST,music.rupture(843.5f).sound)
        music.lock(215.99f,1)
        music.reset()
        assertSame(hit,music.hit())
        assertEquals(LockMusic.Sound.BURST,music.rupture(844f).sound)
        assertEquals(74f,pitch(music.lock(216f,2)),.001f)
    }
}
