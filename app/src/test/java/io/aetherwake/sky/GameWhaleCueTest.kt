package io.aetherwake.sky

import org.junit.Assert.*
import org.junit.Test

class GameWhaleCueTest {
    private val calls=listOf(18,169,268,355,488,533,573,600,624,875,917,966)

    @Test fun eachFirstActCallCrossesOnceAtEveryRefreshRateAndWithJitter() {
        for(hz in listOf(24,25,47,50,60,61,72,90,0)) {
            val game=Game()
            val heard=mutableListOf<Float>()
            game.onCue={ if(it==GameCue.WHALE)heard.add(game.time) }
            game.start()
            val jitter=floatArrayOf(1f/25,1f/90,1f/47,1f/61,1f/72)
            var frame=0
            while(!game.menu && game.time<GameChapter.MIRROR.start) {
                val dt=if(hz==0)jitter[frame++%jitter.size] else 1f/hz
                game.step(dt,game.demoAimX,game.demoAimY,false,true)
            }
            assertEquals("$hz Hz",GameChapter.MIRROR,game.chapter)
            assertEquals("$hz Hz $heard",calls.size,heard.size)
            for((expected,actual) in calls.zip(heard)) {
                assertTrue("$hz Hz expected $expected got $actual",
                    actual>=expected && actual<=expected+1f/60+.0001f)
            }
        }
    }

    @Test fun directEntryAndRetrySkipEarlierCallsAndIncludeExactBoundaries() {
        val game=Game()
        val heard=mutableListOf<Float>()
        game.onCue={ if(it==GameCue.WHALE)heard.add(game.time) }
        game.start(GameChapter.MEMORY)
        assertTrue(heard.isEmpty())
        repeat(95*64) { game.step(1f/64,game.demoAimX,game.demoAimY,false,true) }
        assertEquals(listOf(875f),heard)
        while(!game.menu && game.time<915f) {
            game.hurt()
            game.step(1f/64,game.demoAimX,game.demoAimY,false,true)
        }
        assertTrue(game.canRetry)
        game.retry()
        assertEquals(GameChapter.MEMORY.start,game.time,0f)
        while(!game.menu && game.time<997f)game.step(1f/64,game.demoAimX,game.demoAimY,false,true)
        assertEquals(listOf(875f,875f,917f,966f),heard)
    }
}
