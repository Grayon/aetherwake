package io.aetherwake.sky.content

import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GamePhase

internal data class FlightPreferences(
    val assisted:Boolean=false, val muted:Boolean=false, val fullBest:Int=0,
    val savedChapter:GameChapter?=null, val eyeAim:Boolean=true
) {
    companion object {
        fun read(values:Map<String,*>):FlightPreferences = FlightPreferences(
            assisted=values["assisted"] as? Boolean ?: false,
            muted=values["mute"] as? Boolean ?: false,
            fullBest=(values["fullBest"] as? Int)?.coerceAtLeast(0) ?: 0,
            savedChapter=(values["savedChapter"] as? Int)?.let { GameChapter.entries.getOrNull(it) },
            eyeAim=values["eyeAim"] as? Boolean ?: true
        )
    }
}

/** A handoff changes ownership without crossing a chapter boundary. */
internal class FlightProgress(private val save:(GameChapter?)->Unit) {
    var ranked=false
        private set

    fun begin(start:GameChapter, watching:Boolean, practice:Boolean) {
        ranked=!watching && !practice && start==GameChapter.NIGHT
    }

    fun end() { ranked=false }

    fun takeOver(chapter:GameChapter, phase:GamePhase, practice:Boolean) {
        ranked=false
        if(phase!=GamePhase.WON)record(chapter,phase,watching=false,practice=practice)
    }

    fun record(chapter:GameChapter, phase:GamePhase, watching:Boolean, practice:Boolean) {
        if(watching || practice)return
        when(phase) {
            GamePhase.WON -> save(null)
            GamePhase.TITLE, GamePhase.LOST -> Unit
            else -> if(chapter!=GameChapter.NIGHT)save(chapter)
        }
    }
}
