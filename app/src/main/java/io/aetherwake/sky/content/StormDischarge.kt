package io.aetherwake.sky.content

import kotlin.math.*
import kotlin.random.Random

/**
 * One distant discharge in flight-frame metres. All strips and scatter lobes
 * share a single indexed mesh. Rebuild its geometry once per storm event,
 * including after chapter jumps. Only the current changes on the return stroke.
 */
internal class StormDischarge {
    private companion object {
        const val FORKS = 6
        const val LOBES = 7
        const val SPOKES = 16
        val rings = floatArrayOf(.064f, .168f, .354f, .65f, 1f)
        val scattering = floatArrayOf(1f, .76f, .41f, .136f, .027f, 0f)

        fun smooth(lo: Float, hi: Float, t: Float): Float {
            val f = ((t - lo) / (hi - lo)).coerceIn(0f, 1f)
            return f * f * (3f - 2f * f)
        }
    }

    // Centre lines in perspective slopes, with individual depth samples.
    // Each finer tier gets fewer profile samples and smaller branching steps.
    private class Channel(val n: Int, val radius: FloatArray, val profile: FloatArray) {
        val u = FloatArray(n + 1)
        val v = FloatArray(n + 1)
        val depth = FloatArray(n + 1)
        val cols = radius.size * 2 - 1
        val count = cols * (n + 1)
        var start = 0f
        var span = 1f
    }

    private val paths = Array(1 + FORKS * 3) { i ->
        when {
            i == 0 -> Channel(256, floatArrayOf(0f,.00054f,.00145f,.0045f,.014f),
                floatArrayOf(1f,.69f,.19f,.036f,0f))
            i <= FORKS -> Channel(64, floatArrayOf(0f,.00065f,.00172f,.0062f),
                floatArrayOf(1f,.45f,.089f,0f))
            else -> Channel(16, floatArrayOf(0f,.00073f,.00243f),
                floatArrayOf(1f,.21f,0f))
        }
    }
    private val scatterStart = paths.sumOf { it.count }
    private val count = scatterStart + LOBES * (1 + SPOKES * rings.size)
    val x = FloatArray(count)
    val y = FloatArray(count)
    val z = FloatArray(count)
    val red = FloatArray(count)
    val green = FloatArray(count)
    val blue = FloatArray(count)
    private val strength = FloatArray(count)
    private val progress = FloatArray(count)
    private var event = -1
    private var nextPath = 0
    private var firstVertex = 0
    private lateinit var sequence: Random

    val indices = ShortArray(paths.sumOf { it.n * (it.cols - 1) * 6 } +
        LOBES * SPOKES * (rings.size * 2 - 1) * 3).apply {
        var k = 0
        var first = 0
        fun triangle(a: Int, b: Int, c: Int) {
            this[k++] = a.toShort()
            this[k++] = b.toShort()
            this[k++] = c.toShort()
        }
        for (p in paths) {
            for (row in 0 until p.n) for (col in 1 until p.cols) {
                val i = first + row * p.cols + col
                triangle(i - 1, i, i + p.cols)
                triangle(i + p.cols, i + p.cols - 1, i - 1)
            }
            first += p.count
        }
        repeat(LOBES) {
            for (r in rings.indices) for (s in 0 until SPOKES) {
                val a = first + 1 + r * SPOKES + s
                val b = first + 1 + r * SPOKES + (s + 1) % SPOKES
                if (r == 0) triangle(first, a, b) else {
                    triangle(a - SPOKES, a, b)
                    triangle(b, b - SPOKES, a - SPOKES)
                }
            }
            first += 1 + SPOKES * rings.size
        }
    }

    private fun point(i: Int, u: Float, v: Float, depth: Float, q: Float, power: Float) {
        x[i] = u * depth
        y[i] = v * depth
        z[i] = -depth
        progress[i] = q
        strength[i] = min(1f, power) * smooth(.018f, .092f, u * u + v * v)
    }

    /** Recursive transverse displacement preserves large-scale kinks under fine detail. */
    private fun split(p: Channel, a: Int, b: Int, rng: Random) {
        if (b == a + 1) return
        val m = (a + b) / 2
        val dx = p.u[b] - p.u[a]
        val dy = p.v[b] - p.v[a]
        val t = .36f + .28f * rng.nextFloat()
        val rough = .135f + .118f * (1f - smooth(.015f, .29f, abs(dx) + abs(dy)))
        val h = (2f * rng.nextFloat() - 1f) * rough
        p.u[m] = p.u[a] + t * dx - h * dy
        p.v[m] = p.v[a] + t * dy + h * dx
        p.depth[m] = p.depth[a] + t * (p.depth[b] - p.depth[a]) +
            (rng.nextFloat() - .5f) * 11f * (abs(dx) + abs(dy))
        split(p, a, m, rng)
        split(p, m, b, rng)
    }

    // Build a few paths per frame before a strike. A seek straight to an
    // active stroke finishes the remaining paths synchronously, in the same order.
    private fun prepare(id: Int, through: Int = paths.size) {
        if (id != event) {
            event = id
            sequence = Random(id * 37813 + 863)
            nextPath = 0
            firstVertex = 0
        }
        if (nextPath > through || nextPath > paths.size) return
        val rng = sequence
        val side = if (id % 2 == 0) -1f else 1f
        val main = paths[0]
        while (nextPath <= through && nextPath < paths.size) {
            val j = nextPath++
            val p = paths[j]
            val fine = j > FORKS
            val n = p.n
            if (j == 0) {
                // Some discharges stay in the cloud deck. Spread those high above
                // the steering range instead of dropping every strike vertically.
                val high = id % 7 == 3 || id % 7 == 6
                p.u[0] = side * (if (high) .026f else .32f) + side * .286f * rng.nextFloat()
                p.v[0] = (if (high) .654f else .795f) + .194f * rng.nextFloat()
                p.u[n] = side * (if (high) .68f else .326f) + side * .287f * rng.nextFloat()
                p.v[n] = (if (high) .458f else .063f) - .297f * rng.nextFloat()
                p.depth[0] = 89f + 17f * rng.nextFloat()
                p.depth[n] = 76f + 19f * rng.nextFloat()
            } else {
                val parent = if (fine) paths[1 + (j - FORKS - 1) / 2] else main
                val at = if (fine) .16f + .55f * rng.nextFloat()
                    else .085f + (j - 1 + .848f * rng.nextFloat()) * .13f
                val join = (at * parent.n).roundToInt()
                val radius = if (fine) .035f + .094f * rng.nextFloat() else .128f + .251f * rng.nextFloat()
                val sign = if (rng.nextBoolean()) 1f else -1f
                val angle = sign * (.436f + 1.29f * rng.nextFloat())
                p.start = parent.start + parent.span * join / parent.n
                p.span = radius * .756f
                p.u[0] = parent.u[join]
                p.v[0] = parent.v[join]
                p.depth[0] = parent.depth[join]
                p.u[n] = p.u[0] + radius * sin(angle)
                p.v[n] = p.v[0] - radius * cos(angle)
                p.depth[n] = p.depth[0] + radius * (rng.nextFloat() - .5f) * 43f
            }
            split(p, 0, n, rng)
            val width = .77f + .44f * rng.nextFloat()
            val peak = when {
                fine -> .104f + .184f * rng.nextFloat()
                j > 0 -> .285f + .304f * rng.nextFloat()
                else -> .94f
            }
            var rough = 0f
            for (i in 0..n) {
                val t = i.toFloat() / n
                rough = rough * .68f + (rng.nextFloat() - .5f) * .29f
                val taper = if (j == 0) smooth(0f,.148f,t) * (1f - smooth(.81f,1f,t))
                    else (1f - smooth(.36f,1f,t)) * (1f - .47f*t)
                val power = peak * taper * (.88f + rough)
                val w = width * (.995f + rough) * (if (j == 0) 1.06f - .26f*t else 1f - .45f*t)
                val centre = firstVertex + p.cols / 2
                val q = p.start + t * p.span
                for (k in p.radius.indices) {
                    // Broader halo follows a smoother tangent to avoid folds on short turns.
                    val d = max(1, k - 1)
                    val a = max(0, i - d)
                    val b = min(n, i + d)
                    val dx = p.u[b] - p.u[a]
                    val dy = p.v[b] - p.v[a]
                    val r = p.radius[k] * w / max(1e-6f, sqrt(dx*dx + dy*dy))
                    val e = power * p.profile[k]
                    point(centre+k, p.u[i] - dy*r, p.v[i] + dx*r, p.depth[i], q, e)
                    if (k > 0) point(centre-k, p.u[i] + dy*r, p.v[i] - dx*r, p.depth[i], q, e)
                }
                firstVertex += p.cols
            }
        }
        if (through < paths.size) return
        nextPath++
        var first = scatterStart
        // Low-contrast, overlapping scatter pools at forks and cloud contacts.
        // Stored in the same draw as the filaments, never in LightField.
        for (j in 0 until LOBES) {
            val p = if (j < 5) main else paths[1 + rng.nextInt(FORKS)]
            val q = if (j < 5) .062f + j * .205f + .08f * rng.nextFloat() else .62f
            val i = (q * p.n).roundToInt()
            val u = p.u[i]
            val v = p.v[i]
            val depth = p.depth[i] + 2f
            val step = p.start + q * p.span
            val width = if (j == 1) .56f else .099f + .163f * rng.nextFloat()
            val height = width * (.42f + .47f * rng.nextFloat())
            val roll = rng.nextFloat() - .5f
            val power = if (j >= 5) .102f else .173f + .119f * rng.nextFloat()
            point(first++, u, v, depth, step, power)
            for (r in rings.indices) for (s in 0 until SPOKES) {
                val angle = (2 * PI / SPOKES * s).toFloat()
                val factor = rings[r] * (1f + .139f * sin(3f * angle + j))
                val dx = width * factor * cos(angle)
                val dy = height * factor * sin(angle)
                point(first++, u + dx - dy*roll, v + dy + dx*roll, depth, step, power * scattering[r+1])
            }
        }
    }

    /** Uses SkyPassage's original two-pulse envelope and visibility threshold. */
    fun update(time: Float, phase: Float, bolt: Float, aimU: Float, aimV: Float,
               storm: Boolean = false): Boolean {
        if (bolt <= .19f) {
            if (storm && phase >= 9.08f) {
                prepare(((time + 1.35f) / 9.63f).toInt() + 1, ((phase - 9.08f) * 40f).toInt())
            }
            return false
        }
        prepare(((time + 1.35f) / 9.63f).toInt())
        val echo = phase > .5f
        val gain = bolt * smooth(.19f, .315f, bolt)
        for (i in x.indices) {
            val q = progress[i]
            val scatter = i >= scatterStart
            val branch = !scatter && i >= paths[0].count
            // A dim stepped leader descends. The bright return wave travels back
            // up the same channel before the original, weaker second pulse.
            val leader = smooth(.011f, .028f, phase - .049f*q)
            val back = smooth(.073f, .102f, phase + .032f*q)
            // Cooler streamers die unevenly from the tips. A weaker second
            // pulse lights mostly the main channel.
            val pulse = when {
                echo -> if (branch) .21f else 1f
                branch -> (.236f*leader + .764f*back) *
                    (1f - .95f*smooth(.128f, .21f + .142f*strength[i], phase))
                else -> .236f*leader + .764f*back
            }
            val du = x[i] / -z[i] - aimU
            val dv = y[i] / -z[i] - aimV
            val mask = smooth(.003f, .026f, du*du + dv*dv)
            val e = strength[i] * gain * pulse * mask
            val hot = if (scatter || branch) 0f else back * strength[i]
            red[i] = e * (.401f + .363f*hot)
            green[i] = e * (.651f + .249f*hot)
            blue[i] = e
        }
        return true
    }
}
