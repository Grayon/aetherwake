package io.aetherwake.sky.content

import kotlin.math.*

/** Playback variation follows the flight and narrative clocks. A chapter
 * restart gives the same delivery, independent of display refresh rate. */
internal class CreatureFoley {
    enum class Layer { CHEST, DRAW, FIN, SPRAY }
    data class Passage(val at:Float,val layer:Layer,val level:Float,val pan:Float,val rate:Float)

    private companion object {
        // Offset each take by the time to its pressure crest.
        // Leave room for the original call, answer and valve sounds.
        val passes=arrayOf(
            Passage(166.08f,Layer.CHEST,.53f,.17f,1.04f),
            Passage(263.73f,Layer.DRAW,.49f,-.21f,.98f),
            Passage(271.60f,Layer.CHEST,.32f,.07f,.87f),
            Passage(485.23f,Layer.CHEST,.42f,-.08f,1.11f),
            Passage(491.64f,Layer.FIN,.56f,-.07f,1.13f),
            Passage(568.12f,Layer.DRAW,.43f,.45f,.864f),
            Passage(578.97f,Layer.FIN,.44f,.14f,.93f),
            Passage(582.54f,Layer.SPRAY,.42f,-.37f,1.04f),
            Passage(587.92f,Layer.CHEST,.41f,.18f,.91f),
            Passage(595.91f,Layer.DRAW,.56f,-.28f,1.036f),
            Passage(607.47f,Layer.CHEST,.48f,.35f,.947f),
            Passage(611.07f,Layer.SPRAY,.46f,-.49f,.914f),
            Passage(616.44f,Layer.FIN,.58f,.03f,.78f),
            Passage(2034.32f,Layer.SPRAY,.26f,-.12f,.83f),
            Passage(2041.20f,Layer.FIN,.35f,-.12f,.817f),
            Passage(2065.53f,Layer.SPRAY,.21f,-.29f,.963f),
            Passage(2075.93f,Layer.CHEST,.22f,-.18f,.834f),
        )
    }

    /** One shot at most per frame. Never audition missed events after a seek. */
    fun passage(previous:Float,now:Float):Passage? {
        if(now<=previous || now-previous>.25f || now<passes.first().at || previous>=passes.last().at)
            return null
        var lo=0
        var hi=passes.size
        while(lo<hi) {
            val mid=(lo+hi) ushr 1
            if(passes[mid].at<=previous)lo=mid+1 else hi=mid
        }
        return if(lo<passes.size && passes[lo].at<=now)passes[lo] else null
    }

    private var lastVoice=-10f
    private var lastSample=-1f
    private var lastBank=-10f
    private var side=0f
    private var bank=0f
    fun reset() {
        lastVoice=-10f
        lastSample=-1f
        lastBank=-10f
        side=0f
        bank=0f
    }

    /** Signed outside-wing load. Trigger only during a tightening turn,
     * never on the way out, in a barrel roll, or after a time discontinuity. */
    fun carve(t:Float,command:Float):Float {
        val dt=t-lastSample
        lastSample=t
        if(dt<=0f||dt>.25f||t<27f||t in 1198f..1551f||t>2079f) {
            bank=command
            side=0f
            if(dt<0f)lastBank=t-2f
            return 0f
        }
        val before=bank
        bank+=(command-bank)*(1f-exp(-dt*7.7f))
        if(abs(bank)<.218f)side=0f
        val rate=(bank-before)*sign(bank)/dt
        if(abs(bank)<.407f||rate<.49f||side*bank>0f||t-lastBank<1.18f)return 0f
        side=sign(bank)
        lastBank=t
        return side*(.81f*abs(bank)+.19f*rate).coerceIn(.25f,1f)
    }

    // The lighter recovery after a strong bank and the lower, slower
    // stroke against the air on the way out of a dive must sound different.
    fun beat(time:Float,force:Float,dive:Float,bank:Float):Float =
        (.91f+.131f*force-.043f*dive+.04f*abs(bank)+
            .027f*sin(time*2.477f)+.016f*cos(time*5.743f)).coerceIn(.8f,1.18f)

    // Keep the low call audible under the answering chime. Coalesce two
    // overlapping phrases on the same whale into a single, sustained voice.
    fun voice(time:Float,reply:Boolean):Float {
        if(time>=lastVoice && time-lastVoice<1.96f)return 0f
        lastVoice=time
        val tone=if(reply)1.061f else .939f
        return tone+.034f*sin(.631f*time)-.018f*cos(.175f*time)
    }
}
