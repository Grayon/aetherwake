package io.aetherwake.sky.content

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Time queue drain through the linked limiter. Controls, hashing and file IO
 * are outside the timer. All six tapes must reproduce the original raw PCM. */
class AudioBudgetTest {
    private val names = checkNotNull(File("src/main/res/raw").listFiles()).map { it.nameWithoutExtension }
        .filter { it.startsWith("fx_") && it != "fx_debris" }.sorted()
    private companion object {
        const val WARM = 640
        const val BLOCKS = 1536
        const val FRAMES = 480
    }

    private val pcm = FxBank.load(File("src/main/assets", FxBank.FILE).inputStream(), names)
    private val ir = Hrtf.load(File("src/main/assets", Hrtf.FILE).inputStream())
    private val source = ShortArray(2 * 65536) { i ->
        // Integer signal. Independent channels, multiple periods, isolated attacks.
        val t = i / 2
        val u = (t * (if (i % 2 == 0) 197 else 373)) and 65535
        ((u - 32768) / 3 + if (t % 8191 == 0) 19000 else 0).toShort()
    }
    private val ids = listOf("shot", "wind", "motor", "cannon", "boom", "rain", "wing", "burst")
        .map { names.indexOf("fx_$it").also { i -> require(i >= 0) } }.toIntArray()

    private class Case(val label: String, val n: Int, val spatial: Boolean, val move: Boolean,
                       val layers: Int, val drift: Boolean)
    private inner class Fixture(val c: Case) {
        val queue = FxQueue()
        val mixer = FxMixer(pcm, ir)
        val bus = StereoBus()
        val block = FloatArray(2 * FRAMES)
        val music = Array(c.layers) { i -> ScoreStretch().apply { start(source, i * 4129, true) } }
        val handles = IntArray(c.n) { i ->
            queue.play(ids[i % ids.size], .21f, .19f, 2, true, .81f + i * .013f,
                if (c.spatial) 1 + i * 97 else 0)
        }

        fun controls(b: Int) {
            // 30 deterministic updates per second, including gain and pitch ramps.
            if (b * 3 / 10 == (b - 1) * 3 / 10) return
            for (i in handles.indices) {
                val dir = when {
                    !c.spatial -> 0
                    c.move -> 1 + (i * 97 + b * 17) % (37 * 73)
                    else -> 1 + i * 97
                }
                check(queue.change(handles[i], .20f + (b % 7) * .005f, .23f,
                    .85f + (i + b % 9) * .011f, dir))
            }
        }

        fun render(b: Int) {
            queue.drain(mixer)
            mixer.sum(block, FRAMES)
            for (i in music.indices) {
                val speed = if (!c.drift) 1f else if ((b / 127 + i) % 2 == 0) .93f else 1.018f
                music[i].render(block, FRAMES, speed, if (i == 0) .51f else .39f)
            }
            bus.process(block, FRAMES)
        }
    }

    private class Trial(val sha: String, val ns: LongArray)

    private fun trial(c: Case): Trial {
        val f = Fixture(c)
        val dt = LongArray(BLOCKS)
        val digest = MessageDigest.getInstance("SHA-256")
        val packed = ByteArray(f.block.size * 4)
        repeat(WARM) {
            f.controls(it)
            f.render(it)
        }
        for (j in dt.indices) {
            val b = WARM + j
            f.controls(b)
            val start = System.nanoTime()
            f.render(b)
            dt[j] = System.nanoTime() - start
            for (i in f.block.indices) {
                val x = f.block[i]
                check(x.isFinite())
                val bits = x.toRawBits()
                for (k in 0..3) packed[4*i+k] = (bits ushr (8*k)).toByte()
            }
            digest.update(packed)
        }
        assertEquals(c.n, f.mixer.active)
        assertEquals(0, f.mixer.dropped)
        assertEquals(0, f.queue.overflow)
        val sha = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        return Trial(sha, dt)
    }

    // Same whole-microsecond cutoff as WriterTimings. Report the complete second
    // run, including scheduler stalls. Confirm outliers at the same tape offset
    // across replays so one descheduling event cannot fail an otherwise fast run.
    private fun late(ns: Long) = ns / 1000 > 10_000

    private fun measure(c: Case): String {
        val first = trial(c)
        val second = trial(c)
        assertEquals(c.label, first.sha, second.sha)
        val times = second.ns
        val misses = times.count(::late)
        val repeated = times.indices.filter { late(times[it]) && late(first.ns[it]) }
        val confirmed = if (repeated.isEmpty()) 0 else {
            val retry = trial(c)
            assertEquals(c.label, first.sha, retry.sha)
            repeated.count { late(retry.ns[it]) }
        }

        times.sort()
        fun percentile(perMille: Int) = times[(BLOCKS * perMille + 999) / 1000 - 1]
        println("AUDIO case=${c.label} blocks=$BLOCKS p50Ns=${percentile(500)} p95Ns=${percentile(950)} " +
            "p99Ns=${percentile(990)} p999Ns=${percentile(999)} maxNs=${times.last()} late=$misses " +
            "confirmedLate=$confirmed sha256=${second.sha}")
        assertEquals("${c.label} repeatable 10 ms deadline misses", 0, confirmed)
        assertTrue("${c.label} p99 exceeds 10 ms", !late(percentile(990)))
        return first.sha
    }

    @Test fun deterministicCombatBus() {
        val cases = arrayOf(
            Case("dry18", 18, false, false, 1, false),
            Case("fixed18", 18, true, false, 1, false),
            Case("turn18", 18, true, true, 1, false),
            Case("drift18", 18, true, true, 1, true),
            Case("two24", 24, true, true, 2, true),
            Case("music2", 0, false, false, 2, true)
        )
        // SHA-256 over little-endian raw float PCM after the linked limiter.
        val golden = mapOf(
            "dry18" to "89448eba242bdce48d87fe6a8f0fe25b3e341fcd98d26b1bd0deab76d28977ee",
            "fixed18" to "58be9fbf5e569474ebacc480f08607f1c8fd3982275edb71d9df78ac2bc45898",
            "turn18" to "ae8b2a15c1119caa58af298fb2c7aedb9e620a41279bd653886831b259a709d0",
            "drift18" to "4ea5ecaeca821ce11aa24f5f0dddce0443fd7a465e15cc90c6afbd293649b306",
            "two24" to "1b9fbe42e1e5a2c8f0753c7e3e6301defda38af983cb0d69b9a00acb2f6e1489",
            "music2" to "5332776477f46ca67eb78d49e84d4388ed34d3e5555da2e1d24fcf3f795dd203"
        )
        // Compare the whole set so a bank edit reports every affected render at once.
        assertEquals(golden, cases.associate { it.label to measure(it) })
    }
}
