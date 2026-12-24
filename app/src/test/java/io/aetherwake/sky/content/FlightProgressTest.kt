package io.aetherwake.sky.content

import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GamePhase
import org.junit.Assert.*
import org.junit.Test

class FlightProgressTest {
    @Test fun malformedFieldsFallBackIndependently() {
        val valid=mapOf<String,Any?>("assisted" to true,"mute" to true,"fullBest" to 649950,
            "savedChapter" to GameChapter.ASH.ordinal)
        val expected=FlightPreferences(true,true,649950,GameChapter.ASH)
        assertEquals(expected,FlightPreferences.read(valid))
        assertEquals(FlightPreferences(),FlightPreferences.read(emptyMap<String,Any>()))
        for(key in valid.keys) {
            val recovered=when(key) {
                "assisted" -> expected.copy(assisted=false)
                "mute" -> expected.copy(muted=false)
                "fullBest" -> expected.copy(fullBest=0)
                else -> expected.copy(savedChapter=null)
            }
            assertEquals(key,recovered,FlightPreferences.read(valid-key))
            val wrongPrimitive=if(valid[key] is Boolean)1 else true
            for(bad in listOf(null,"true","17",wrongPrimitive,1L,Long.MAX_VALUE,1.0f,setOf("1"))) {
                assertEquals("$key = $bad",recovered,FlightPreferences.read(valid+(key to bad)))
            }
        }
    }

    @Test fun bestCannotBeNegativeAndOrdinalsAreBoundsChecked() {
        for(ordinal in listOf(Int.MIN_VALUE,-1,GameChapter.entries.size,Int.MAX_VALUE)) {
            assertEquals(FlightPreferences(),FlightPreferences.read(mapOf(
                "fullBest" to Int.MIN_VALUE,"savedChapter" to ordinal)))
        }
        for(chapter in GameChapter.entries) {
            assertEquals(chapter,FlightPreferences.read(mapOf("savedChapter" to chapter.ordinal)).savedChapter)
        }
    }

    @Test fun takeoverPersistsManualChapterBeforeAnotherTickAndNeverRanks() {
        val values=mutableMapOf<String,Int>()
        val progress=FlightProgress { chapter ->
            if(chapter==null)values.remove("savedChapter") else values["savedChapter"]=chapter.ordinal
        }
        fun reopened()=FlightPreferences.read(values).savedChapter
        progress.begin(GameChapter.NIGHT,watching=false,practice=false)
        assertTrue(progress.ranked)
        progress.record(GameChapter.PASS,GamePhase.DAWN,watching=false,practice=false)
        assertEquals(GameChapter.PASS,reopened())
        progress.begin(GameChapter.ASH,watching=true,practice=false)
        progress.record(GameChapter.ASH,GamePhase.VOLCANIC,watching=true,practice=false)
        assertEquals(GameChapter.PASS,reopened())
        progress.takeOver(GameChapter.ASH,GamePhase.VOLCANIC,practice=false)
        assertEquals(GameChapter.ASH,reopened())
        assertFalse(progress.ranked)
        progress.record(GameChapter.HOME,GamePhase.WON,watching=false,practice=false)
        assertNull(reopened())
        assertFalse(progress.ranked)
    }

    @Test fun practiceSpectatorsAndNightHandoffsDoNotReplaceTheManualSave() {
        val writes=mutableListOf<GameChapter?>()
        val progress=FlightProgress { writes.add(it) }
        progress.begin(GameChapter.NIGHT,false,true)
        assertFalse(progress.ranked)
        progress.takeOver(GameChapter.ASH,GamePhase.VOLCANIC,practice=true)
        progress.takeOver(GameChapter.NIGHT,GamePhase.DAWN,practice=false)
        progress.record(GameChapter.HOME,GamePhase.WON,watching=true,practice=false)
        progress.record(GameChapter.HOME,GamePhase.WON,watching=false,practice=true)
        progress.record(GameChapter.MEMORY,GamePhase.LOST,watching=false,practice=false)
        assertTrue(writes.isEmpty())
        progress.begin(GameChapter.MIRROR,false,false)
        assertFalse(progress.ranked)
    }
}
