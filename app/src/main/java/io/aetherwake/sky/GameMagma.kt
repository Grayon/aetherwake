package io.aetherwake.sky

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** A local tangent to the caldera in the volcanic panorama. Keep the
 * yawing rock, its incandescent lip and its reflection on the same datum. */
internal object GameMagma {
    fun clearance(dive: Float) = 5.36f - 1.48f * dive

    fun slope(x: Float, depth: Float, t: Float, dive: Float): Float {
        val bank = (abs(x) / max(12f, depth) - .19f).coerceIn(0f, .68f)
        return .168f + .138f * bank - .096f * dive - .027f * sin(.19f * t)
    }

    fun rock(x: Float, depth: Float, radius: Float, slot: Int, t: Float, dive: Float): Float {
        val level = -clearance(dive) - depth * slope(x, depth, t, dive)
        val lip = if (slot >= 16) .034f else .113f
        return level + radius * (lip + .069f * sin(2.41f * slot))
    }
}
