package io.aetherwake.sky.content

import io.aetherwake.sky.GameChapter

/** The live HUD observes only active flight fields and chapter title windows.
 * End-of-run settlement statistics belong exclusively to the hangar Status. */
internal data class InstrumentView(
    val objective: String, val hp: Int, val score: Int, val combo: Int, val boss: Float,
    val danger: Boolean, val hurt: Boolean, val time: Float, val chapter: GameChapter,
    val locks: Int, val cinematic: Boolean, val escort: Int, val summary: Status? = null,
    val assisted: Boolean = false
) {
    val report get() = summary != null
}

// A failed session is paused before the independent recovery panel takes over.
// Avoid reading Status at all when there is no active instrument panel.
internal inline fun instrumentView(flying: Boolean, paused: Boolean, status: () -> Status): InstrumentView? {
    if (!flying || paused) return null
    val st = status()
    val age = st.time - st.chapter.start
    val clock = if (age in 0f..5.6f && st.time > 10f) st.time else 0f
    return InstrumentView(st.objective, st.hp, st.score, st.combo, st.boss, st.danger, st.hurt,
        clock, st.chapter, st.locks, st.cinematic, st.escort, null, st.assisted)
}
