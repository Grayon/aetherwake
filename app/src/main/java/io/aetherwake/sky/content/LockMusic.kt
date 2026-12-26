package io.aetherwake.sky.content

import kotlin.math.pow

/** A note for every acquisition. The player sets the rhythm, never a quantizer. */
internal class LockMusic {
    enum class Sound { PRISM, FULL, FAN, FLECK, BURST, EMBER }
    class Note(val sound:Sound, val level:Float, val rate:Float, val priority:Int)

    private class Phrase(root:Int, vararg pitches:Int) {
        // The glass is struck at F5. The bow releases into a low D3 and fifth.
        private val notes = Array(8) { i ->
            Note(if(i==7) Sound.FULL else Sound.PRISM, accent[i], ratio(pitches[i]-77), 3)
        }
        private val fan = Array(8) { i ->
            Note(Sound.FAN, .34f+.006f*i, ratio(root-50), 3)
        }

        fun lock(count:Int) = notes[count.coerceIn(1,8)-1]
        fun release(count:Int) = fan[count.coerceIn(1,8)-1]
    }

    private class Cue(val start:Float, val opening:Phrase, vararg val changes:Pair<Float,Phrase>) {
        fun phrase(time:Float) = changes.lastOrNull { it.first<=time }?.second ?: opening
    }

    companion object {
        private fun ratio(semitones:Int) = 2.0.pow(semitones/12.0).toFloat()
        private val accent = floatArrayOf(.36f,.331f,.35f,.378f,.355f,.37f,.404f,.48f)

        // MIDI pitches, A4=440. First four notes quote the chapter, the
        // second half answers and opens upwards towards the full salvo.
        private val harbour = Phrase(47, 71,74,78,81,78,83,81,86)
        private val flight  = Phrase(50, 69,74,76,78,76,81,83,86)
        private val hunt    = Phrase(47, 66,71,73,74,78,81,83,86)
        private val gale    = Phrase(47, 71,74,76,78,74,81,78,83)
        private val cable   = Phrase(47, 71,78,74,76,78,81,78,83)
        private val iron    = Phrase(50, 69,74,77,79,81,77,84,86)
        private val pulse   = Phrase(52, 71,76,79,76,81,83,86,88)
        private val furnace = Phrase(45, 69,72,76,79,76,81,84,88)
        private val blaze   = Phrase(49, 68,73,75,76,80,83,85,88)
        private val dawn    = Phrase(50, 74,76,81,83,78,81,86,88)
        private val pod     = Phrase(50, 69,74,78,76,81,78,83,86)
        private val rising  = Phrase(52, 71,76,78,80,78,83,85,88)
        private val calf    = Phrase(50, 76,74,69,76,78,81,83,86)
        private val frost   = Phrase(55, 67,71,74,76,71,79,81,86)
        private val ice     = Phrase(53, 69,72,74,69,77,79,84,86)
        private val tide    = Phrase(52, 71,76,79,81,76,83,86,88)
        private val gate    = Phrase(50, 69,74,77,79,74,81,84,86)
        private val bronze  = Phrase(50, 74,76,78,81,76,83,81,86)
        private val mask    = Phrase(48, 72,74,76,79,74,81,79,84)
        private val ray     = Phrase(55, 67,74,77,79,74,82,84,86)
        private val shadow  = Phrase(53, 72,75,77,72,80,82,84,87)
        private val lava    = Phrase(48, 67,72,75,79,77,82,79,84)
        private val ash     = Phrase(50, 74,72,69,74,77,81,84,86)
        private val summit  = Phrase(50, 69,74,76,78,81,83,86,88)
        private val sun     = Phrase(52, 71,76,79,83,81,86,83,88)
        private val home    = Phrase(50, 76,74,69,74,78,81,83,86)

        // Absolute seconds match score.py and voyage.py, including
        // transpositions inside movements. No timer runs while paused.
        private val cues = arrayOf(
            Cue(0f,harbour),
            Cue(42f,flight, 116f to hunt, 132f to flight, 150f to gale),
            Cue(155f,gale),
            Cue(200f,cable, 216f to iron, 224f to cable, 242f to pulse, 258f to cable),
            Cue(290f,iron, 327f to pulse, 343f to hunt),
            Cue(390f,pulse, 406f to hunt, 423f to furnace, 439f to pulse, 455f to iron),
            Cue(470f,hunt, 488f to blaze, 504f to hunt, 520f to pulse, 535f to flight),
            Cue(553f,dawn),
            Cue(645f,pod),
            Cue(780f,flight, 806f to harbour, 825f to rising, 845f to hunt, 861f to iron,
                869f to gale, 880f to pulse, 891f to flight, 906f to dawn, 923f to hunt,
                938f to pulse, 946f to flight, 965f to pod),
            Cue(997f,calf, 1052f to tide, 1077f to calf),
            Cue(1095f,frost, 1115f to calf, 1133f to tide, 1162f to ice, 1179f to tide),
            Cue(1200f,tide, 1265f to gate),
            Cue(1310f,bronze, 1366f to gate, 1382f to mask, 1391f to gate),
            Cue(1420f,ray, 1474f to shadow, 1490f to ray),
            Cue(1550f,lava, 1628f to iron),
            Cue(1660f,ash, 1700f to tide, 1722f to calf, 1752f to ash),
            Cue(1770f,summit, 1789f to hunt, 1810f to rising, 1830f to hunt, 1842f to rising),
            Cue(1880f,sun, 1952f to gate, 1981f to sun, 2019.5f to summit),
            Cue(2030f,home)
        )
        fun starts() = FloatArray(cues.size) { cues[it].start }
        private fun phrase(time:Float) = (cues.lastOrNull { it.start<=time } ?: cues.first()).phrase(time)
        // +2 dB on enemy feedback only. Preserve the Sound edit's relative
        // levels and leave launch, incoming fire and scripted blasts unchanged.
        private val impactGain = 10.0.pow(2.0/20.0).toFloat()
        private val impacts = floatArrayOf(1.08f,.97f,1.13f,1.02f).map { Note(Sound.FLECK,.24f*impactGain,it,1) }
        private val burst = Note(Sound.BURST,.69f*impactGain,.96f,2)
        private val sparks = floatArrayOf(.98f,1.13f,1.07f,1.21f).map { Note(Sound.EMBER,.40f*impactGain,it,1) }
    }

    // Keep a contiguous run in one key, even when it straddles a modulation.
    private var active = cues.first().opening
    private var lastLock = -10f
    private var lastBreak = -10f
    private var lastBlast = -10f
    private var hitIndex = 0
    private var sparkIndex = 0

    private fun line(time:Float, count:Int):Phrase {
        if(count<=1 || time-lastLock !in 0f..2f)active=phrase(time)
        return active
    }

    fun lock(time:Float, count:Int):Note {
        val note=line(time,count).lock(count)
        lastLock=time
        return note
    }

    fun release(time:Float, count:Int) = line(time,count).release(count)
    fun hit() = impacts[hitIndex++ and 3]

    // Keep the 2.24 s blast distinct from the shorter armour fractures. Renew the tail at 2.5 s even during sustained fire.
    fun rupture(time:Float):Note {
        val close=time-lastBreak in 0f..1.2f && time-lastBlast<2.5f
        lastBreak=time
        if(close)return sparks[sparkIndex++ and 3]
        lastBlast=time
        return burst
    }

    fun reset() {
        lastLock=-10f
        lastBreak=-10f
        lastBlast=-10f
        hitIndex=0
        sparkIndex=0
    }
}
