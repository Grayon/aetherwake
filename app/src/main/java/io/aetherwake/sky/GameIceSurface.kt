package io.aetherwake.sky

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** Perspective of the baked fjord. These are visual positions shared by
 * FlightWorld and the offline sightline test. No actor data is changed. */
internal object GameIceSurface {
    fun slope(x: Float, depth: Float, dive: Float): Float {
        val side = (abs(x) / max(1f, depth) - .07f).coerceIn(0f, .57f)
        return .146f - .095f * dive + .207f * side * ramp(depth, 16f, 70f)
    }

    fun sea(depth: Float, dive: Float, slope: Float) = -3.28f + .68f * dive - slope * depth

    /** Both ice models share the waterline. Slot and attitude vary the draft. */
    fun height(o: GameObject, dive: Float): Float {
        val trim = if (o.pitch > 2f) -.038f else .059f
        return sea(-o.z, dive, slope(o.x, -o.z, dive)) +
            o.size * .5f * (trim + .074f * sin(o.slot * 2.4f))
    }
}
