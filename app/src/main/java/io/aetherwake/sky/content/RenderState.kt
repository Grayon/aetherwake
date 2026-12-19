package io.aetherwake.sky.content

/** Last successful write to one transform property. Never shared across owners. */
internal class VectorState {
    private var valid = false
    private var x = 0
    private var y = 0
    private var z = 0
    private var w = 0

    fun invalidate() { valid = false }

    fun matches(a: Float, b: Float, c: Float, d: Float = 0f) =
        valid && x == a.toRawBits() && y == b.toRawBits() && z == c.toRawBits() && w == d.toRawBits()

    fun remember(a: Float, b: Float, c: Float, d: Float = 0f) {
        x = a.toRawBits()
        y = b.toRawBits()
        z = c.toRawBits()
        w = d.toRawBits()
        valid = true
    }

    inline fun write(x: Float, y: Float, z: Float, w: Float = 0f, setter: () -> Unit) {
        if (matches(x, y, z, w)) return
        invalidate()
        setter()
        remember(x, y, z, w)
    }
}

/** Recenter and sky animation can change independently, even with the same probe. */
internal class ProbeOrientation {
    private val heading = VectorState()
    private val sky = VectorState()

    fun invalidate() {
        heading.invalidate()
        sky.invalidate()
    }

    inline fun write(hx: Float, hy: Float, hz: Float, hw: Float,
                     sx: Float, sy: Float, sz: Float, sw: Float, setter: () -> Unit) {
        if (heading.matches(hx, hy, hz, hw) && sky.matches(sx, sy, sz, sw)) return
        invalidate()
        setter()
        heading.remember(hx, hy, hz, hw)
        sky.remember(sx, sy, sz, sw)
    }
}

internal inline fun <T> fillColor(horizon: Int, dock: Boolean, cool: T, meridian: T, daylight: () -> T) =
    when {
        horizon == 8 -> meridian
        dock -> cool
        else -> daylight()
    }
