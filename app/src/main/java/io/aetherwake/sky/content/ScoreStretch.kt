package io.aetherwake.sky.content

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 48 kHz interleaved stereo. A single audio thread owns this player. Source
 * position is the unwrapped transport clock, not the local waveform offset.
 * Keep 100 ms of decoded audio ahead of it, or the complete track for a loop.
 */
internal class ScoreStretch {
    private companion object {
        const val PCM = 1f / 32768f
        const val HOP = 1536            // 32 ms between splice opportunities
        const val OVERLAP = 768         // 16 ms, complementary Hann windows
        const val SEARCH = 1152
        const val LIMIT = 2496
        const val RAMP = 480
        val fade = FloatArray(OVERLAP) { (.5 - .5*cos(Math.PI*it/(OVERLAP-1))).toFloat() }
    }

    private var source = ShortArray(0)
    private val scratch = FloatArray(2 * (LIMIT + OVERLAP))
    private var length = 0
    private var looping = false
    private var first = 0L
    private var cursor = 0L
    private var previous = 0L
    private var untilHop = 0
    private var overlap = 0
    private var correction = 0f
    private var level = 0f
    private var target = -1f
    private var gainDelta = 0f
    private var ramp = 0

    var position = 0.0
        private set

    fun start(samples: ShortArray, frame: Int, loop: Boolean) {
        source = samples
        length = samples.size / 2
        looping = loop && length > 0
        first = (if (looping) max(0,frame) else frame.coerceIn(0,length)).toLong()
        cursor = first
        position = cursor.toDouble()
        untilHop = HOP
        overlap = 0
        target = -1f
        ramp = 0
    }

    // Joint stereo similarity. The energy denominator penalizes matching a
    // loud attack to its softer echo. No mono sum (opposite phases are valid).
    private fun similarity(a: Int, b: Int, stride: Int): Float {
        var dot = 0f
        var power = 0f
        var i = 0
        while (i < OVERLAP*2) {
            val x = scratch[a+i]
            val y = scratch[a+i+1]
            val u = scratch[b+i]
            val v = scratch[b+i+1]
            dot += x*u+y*v
            power += x*x+y*y+u*u+v*v
            i += stride
        }
        return 2*dot / (power+1f)
    }

    private fun align() {
        val error = (position-cursor).roundToInt()
        val debt = abs(error)
        if (debt < 40) return
        val back = error < 0
        var limit = min(LIMIT, debt+SEARCH)
        if (back) limit = min(limit.toLong(), cursor-first).toInt()
        if (!looping) {
            if (cursor+OVERLAP > length) return
            if (!back) limit = min(limit, length-cursor.toInt()-OVERLAP)
        }
        if (limit < 40) return

        val begin = if (back) cursor-limit else cursor
        var src = (begin % length).toInt()*2
        var peak = 0f
        var energy = 0f
        var i = 0
        val size = (limit+OVERLAP)*2
        while (i < size) {
            val x = source[src++].toFloat()
            val y = source[src++].toFloat()
            scratch[i++] = x
            scratch[i++] = y
            val p = x*x+y*y
            peak = max(peak,p)
            energy += p
            if (src == length*2) src = 0
        }
        // Defer across isolated sharp transients instead of repeating or
        // skipping a percussion hit. Do not defer indefinitely on noisy input.
        if (debt < 864 && peak*(limit+OVERLAP) > energy*42f) return

        val ref = if (back) limit*2 else 0
        val step = if (back) -2 else 2
        var best = min(debt,limit)
        var quality = 1f
        if (energy > size*4f) {
            // Prefer nearby periodic matches. The natural continuation has
            // perfect similarity, so progressively relax it as debt builds up.
            val bias = .00016f
            val late = max(0,debt-440).toFloat()
            val threshold = 1f - bias*debt - late*late*.000004f
            var score = -2f
            // Evaluate only local maxima *before* adding the timing cost.
            // A tiny offset on a low bass note scores well but bends its pitch.
            val start = min(limit,max(40,debt-SEARCH))
            var lag = start
            var prev = similarity(ref,ref+step*(lag-3),14)
            var here = similarity(ref,ref+step*lag,14)
            while (lag+3 <= limit) {
                val next = similarity(ref,ref+step*(lag+3),14)
                if (here >= prev && here >= next) {
                    val value = here - bias*abs(lag-debt)
                    if (value > score) {
                        score = value
                        best = lag
                    }
                }
                prev = here
                here = next
                lag += 3
            }
            if (score == -2f && debt < LIMIT-SEARCH) return
            // Refine the selected peak without bias, at full sample rate.
            val end = min(limit,best+4)
            lag = max(start,best-4)
            quality = -2f
            while (lag <= end) {
                val value = similarity(ref,ref+step*lag,2)
                if (value > quality) {
                    quality = value
                    best = lag
                }
                lag++
            }
            if (quality-bias*abs(best-debt) <= threshold) return
        }
        previous = cursor
        cursor += if (back) -best else best
        overlap = OVERLAP
        // Restore some overlap energy on diffuse material. Correlated tones
        // keep the exact complementary linear blend.
        correction = 1.36f * (1f-quality.coerceIn(0f,1f))
    }

    /** Add into dst[0..frames*2). The first gain is immediate, changes ramp in 10 ms. */
    fun render(dst: FloatArray, frames: Int, speed: Float, gain: Float) {
        val rate = speed.coerceIn(.85f,1.1f).toDouble()
        val requested = gain.coerceIn(0f,1f)
        if (target != requested) {
            if (target < 0f) level = requested
            target = requested
            ramp = if (level == target) 0 else RAMP
            gainDelta = (target-level)/RAMP
        }
        var out = 0
        while (out < frames*2) {
            if (!looping && position >= length) return
            if (untilHop == 0) {
                align()
                untilHop = HOP
            }
            var n = min(frames-out/2,untilHop)
            var remaining = Int.MAX_VALUE
            if (!looping) {
                remaining = ceil((length-position)/rate).toInt()
                n = min(n,remaining)
                if (cursor >= length) {
                    position = min(length.toDouble(),position + (frames-out/2)*rate)
                    return
                }
                remaining = min(remaining,length-cursor.toInt())
            }
            var index = (cursor % length).toInt()*2
            n = min(n,length-index/2)
            var old = 0
            if (overlap > 0) {
                old = (previous % length).toInt()*2
                n = min(n,min(overlap,length-old/2))
            }
            val end = out+2*n
            // A non-unity splice may finish off the natural zero crossing.
            // Soften the final 2 ms without changing exact 1x reproduction.
            val soften = remaining-n < 96 && (rate != 1.0 || position != cursor.toDouble())
            if (overlap == 0 && ramp == 0 && !soften) {
                val scalar = level*PCM
                while (out < end) dst[out++] += source[index++]*scalar
            } else {
                while (out < end) {
                    var l = source[index++].toFloat()
                    var r = source[index++].toFloat()
                    if (overlap > 0) {
                        val w = fade[OVERLAP-overlap]
                        val norm = 1f + correction*w*(1f-w)
                        l = ((source[old++]*(1f-w) + l*w)*norm).coerceIn(-32768f,32767f)
                        r = ((source[old++]*(1f-w) + r*w)*norm).coerceIn(-32768f,32767f)
                        overlap--
                        previous++
                    }
                    if (ramp > 0) {
                        level += gainDelta
                        if (--ramp == 0) level = target
                    }
                    val scale = if (soften) level*min(1f,(--remaining)/96f) else level
                    dst[out++] += l*scale*PCM
                    dst[out++] += r*scale*PCM
                }
            }
            cursor += n
            untilHop -= n
            position += n*rate
            if (!looping && position > length) position = length.toDouble()
        }
    }
}
