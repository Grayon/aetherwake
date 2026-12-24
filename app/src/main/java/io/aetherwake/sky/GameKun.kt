package io.aetherwake.sky

import kotlin.math.*

/** The eye is part of the skinned head. Keep the animal at one scale while
 * moving between the wing, cheek and cornea. Distances are in flight metres.
 * Coordinates here match the lens and the flexure-free skull in leviathan.py.
 */
internal object GameKun {
    const val LENGTH = 504f
    const val RADIUS = LENGTH * .5f
    const val EYE_X = -.221f
    const val EYE_Y = -.025f
    const val EYE_Z = -.530f
    const val SIDE = 1.5707964f

    /** Anchor the outer surface of the left eye. At this heading model +Z
     * runs screen right and -X faces the visitor. Pitch raises the muzzle. */
    fun broadside(w: GameObject, eyeX: Float, eyeY: Float, distance: Float, pitch: Float) {
        val c = cos(pitch)
        val s = sin(pitch)
        val radius = w.size * .5f
        w.yaw = SIDE
        w.pitch = pitch
        w.roll = 0f
        w.place(eyeX - radius * (EYE_Z * c + EYE_Y * s),
            eyeY - radius * (EYE_Y * c - EYE_Z * s), -distance + radius * EYE_X)
    }

    /** Lids close on the two calls. On the report the whale keeps breathing
     * in its own time even though the story has stopped. */
    fun blink(time: Float, rest: Float = -1f): Float {
        if (rest < 0f) return pulse(time,269.8f,271.1f,272.2f,274.1f) +
            pulse(time,601.7f,602.7f,602.83f,604.1f)
        val cycle = rest % 28.76f
        return pulse(cycle,6.3f,7.59f,7.86f,9.6f) +
            pulse(cycle,21.75f,22.82f,23.14f,24.66f)
    }

    private val blows = floatArrayOf(17.5f, 99.5f, 169f, 193f, 252f, 351f, 535f,
        572.5f, 582.5f, 611f, 698f, 736f, 916f, 970.5f, 1001f, 2034f, 2065f)

    // First breath to final airborne wisp. Absolute time makes chapter seeks
    // independent of emitter history, pause duration and frame rate.
    fun breath(t: Float): Float {
        for (at in blows) {
            if (t < at) break
            if (t < at + 4.8f) return t - at
        }
        return -1f
    }

    /** A calf's centre lies inside the animal. Carry the glint outside
     * its moving flukes along the viewing ray, keeping the target's gaze
     * angle and angular size. Only the light moves, never the calf. */
    fun call(wake: GameObject, calf: GameObject) {
        val range = sqrt(calf.x * calf.x + calf.y * calf.y + calf.z * calf.z)
        val k = 1f - min(.68f, (.56f * calf.size + .24f) / max(.01f, range))
        wake.place(calf.x * k, calf.y * k, calf.z * k)
        wake.size *= k
    }

    /** Wide shots hold the rider between us and the animal. Move the pair
     * downrange instead of shrinking them when the flock appears. */
    fun wide(t: Float): Float = when {
        t < 108f -> pulse(t, 97.3f, 99.4f, 104.1f, 106.5f)
        t < 326f -> .49f * pulse(t, 163f, 169f, 220f, 227f) +
            .78f * pulse(t, 255f, 262f, 280f, 286f)
        t < 482f -> .54f * pulse(t, 341f, 347f, 354f, 361f)
        t < 501f -> .89f * pulse(t, 482.8f, 486.3f, 492.3f, 496f)
        t < 780f -> .83f * pulse(t, 526f, 536f, 547f, 556f) +
            .62f * pulse(t, 562f, 574f, 731f, 744f) + .38f * pulse(t, 562f, 574f, 642f, 677f)
        t < 960f -> .54f * pulse(t, 866f, 872f, 882f, 888f) +
            pulse(t, 906f, 911f, 920f, 926f)
        t < 1200f -> pulse(t, 961f, 965f, 1003f, 1012f) +
            .58f * ramp(t, 1172f, 1187f)
        t < 1550f -> .58f * (1f - ramp(t, 1200f, 1206f)) + .94f * ramp(t, 1533f, 1546f)
        t < 1770f -> .94f * (1f - ramp(t, 1550f, 1557f)) + .58f * ramp(t, 1737f, 1750f)
        t < 2020f -> .58f * (1f - ramp(t, 1770f, 1780f))
        else -> ramp(t, 2020f, 2034f)
    }

    /** Offset from the convoy's track. This changes sign once as the
     * pilot arcs towards the glint and banks away from the closing eyelid. */
    fun approach(t: Float): Float = when {
        t < 280f -> ramp(t, 265.7f, 271.7f)
        t < 620f -> ramp(t, 595.2f, 603.2f)
        t < 900f -> ramp(t, 885.5f, 889f)
        else -> ramp(t, 921f, 925f)
    }
}
