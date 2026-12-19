package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/** The same great whale recurs at the storm, the breach and the return into sunlight. */
internal class GameOcean(private val g: Game) {
    private val t get() = g.time
    private var dt = 0f
    private var captiveWhale: GameObject? = null
    private val callTimes = floatArrayOf(18f, 169f, 268f, 355f, 488f, 533f, 573f, 600f, 624f, 875f, 917f, 966f)

    fun sample(step: Float, previous: Float) {
        dt = step
        captiveWhale = null
        // Chapter entry includes only a cue exactly at the start. Use the actual
        // previous sample on forward steps to avoid rounding a second Float window.
        for (at in callTimes) {
            if ((previous < at && at <= t) || (step == 0f && at == t)) g.onCue(GameCue.WHALE)
        }
        when {
            g.harbourPass -> {
                // The brow rises behind the jetty, then runs across our
                // sightline. The pectoral and flukes are still passing
                // when the cut returns to the same rider at the dock.
                val climb = ramp(t, 13.72f, 19.54f)
                val run = (t - 14f) * .1f
                val p = ramp(t, 14.8f, 23.95f)
                val w = whale(GameKun.LENGTH, 0f, 0f, 0f, GameKun.SIDE)
                val distance = 132f - 69.8f * ramp(t, 14.2f, 21.42f) + 6f * ramp(t, 21.5f, 24f)
                val x = 126f - 194f * run - 45f * p - 13f * (1f - ramp(t, 15.5f, 19.4f))
                val y = -.54f + .65f * climb + .047f * sin(.68f*t)
                // Let the near fin clear the rock under the six piles.
                val offshore = 12f * ramp(t, 19.75f, 22.15f)
                GameKun.broadside(w, x, distance*y, distance+offshore, .308f - .295f*climb)
            }
            t in 99f..105f -> {
                val w = whale(GameKun.LENGTH, -87f + (t - 99f) * 24f, 70f - 3.2f * (t - 99f), -224f, -1.289f)
                w.pitch = .095f
                // Roll above the convoy so the near fin clears both the
                // towing ships and the last two floating crags.
                w.roll -= .29f
            }
            t in 166f..214f -> captive()
            t in 214f..326f -> {
                val w = whale(GameKun.LENGTH, 44f * sin(.083f * t), -61f + 19f * cos(.142f * t), -192f, 1.25f)
                if (t < 231f) {
                    val join = 1f - ramp(t, 214f, 231f)
                    w.place(w.x + (51f * sin((t - 183f) * .109f) - w.x) * join,
                        w.y + (-15f + 9f * sin(t * .38f) - w.y) * join,
                        w.z + 3f * join)
                    w.yaw += (.29f + .08f * sin(t * .36f)) * join
                    w.roll += (.12f * sin(.43f * t) - w.roll) * join
                }
                // Follow the chains along the brow, then get close enough to
                // see the first blink. Keep the boats tied to the same body.
                val see = pulse(t, 251f, 264f, 276f, 288f)
                if (see > 0f) {
                    val ox = w.x
                    val oy = w.y
                    val oz = w.z
                    val pitch = w.pitch
                    val roll = w.roll
                    frameEye(w, pulse(t, 258f, 267.3f, 273f, 282f), 32f, .3f)
                    w.place(ox + (w.x - ox) * see, oy + (w.y - oy) * see, oz + (w.z - oz) * see)
                    w.pitch = pitch + (w.pitch - pitch) * see
                    w.roll = roll * (1f - see)
                    w.yaw = 1.25f + (GameKun.SIDE - 1.25f) * see
                }
                if (t > 294f) {
                    val stern = ramp(t, 298f, 317f)
                    val depth = ramp(t, 294f, 310f)
                    w.place(w.x + (21f * sin(.312f * t) - w.x) * stern,
                        w.y + (-44f + 15f * sin(t * .25f) - w.y) * stern,
                        w.z - 131f * depth)
                    w.yaw += (.22f * sin(t * .39f) - w.yaw) * stern
                }
                irons(w, if (t <= 224f) 4 else if (t < 311f) 3 else 2)
            }
            t in 344f..358f -> {
                val u = ramp(t, 344f, 358f)
                val w = whale(GameKun.LENGTH, -67f + 79f * u, 17f - 52f * u,
                    -232f - 72f * u, 1.27f * (1f - u))
                w.pitch = .41f * u
            }
            t in 484f..497f -> {
                // The nose intersects the weakened boiler at 489.5 s, then the flukes clear it.
                val lift = t - 489.5f
                val w = whale(GameKun.LENGTH, -2.2f + lift, -220.60f + 68f * lift, -115f, 0f)
                w.pitch = 1.94f
                w.roll = .12f
            }
            t in 501f..548f -> ascent()
            t in 553f..610f -> {
                if (t <= 568f) {
                    val p = ramp(t, 553f, 568f)
                    val w = whale(17f, -29f + 58f * p, -17f + 35f * p,
                        -54f + 22f * sin(3.14159f * p), -.77f + .51f * p, 1)
                    w.pitch = .53f * p + .07f
                    w.roll = -.26f * cos(.8f * t)
                    if (t in 557f..564f) follow(w, 31, "注视蓝光 · 跟随鲸犊")
                }
                if (t >= 562f) passage()
            }
            t in 610f..<780f -> migration(t - 610f)
            t in 885.5f..889f -> eye(pulse(t, 885.5f, 886.6f, 888f, 889f), .17f)
            t in 869f..891f -> {
                val w = whale(GameKun.LENGTH, 38f * sin(.184f * t), 20f * cos(.24f * t), -197f, 1.35f)
                irons(w, 3)
            }
            t in 921f..925f -> eye(pulse(t, 921f, 922.8f, 924f, 925f), .25f)
            t in 907f..921f -> {
                val w = whale(GameKun.LENGTH, 56f * cos(.25f * t), -9f, -182f, 1.41f)
                wound(w)
                irons(w, 2, true)
                if (t in 907.5f..913f) follow(w, 35, "注视伤口 · 唤醒鲸歌", scar = true)
            }
            t >= 965f -> migration((t - 965f) * 1.29f + 121f)
        }
    }

    private fun whale(size: Float, x: Float, y: Float, z: Float, yaw: Float, slot: Int = 0): GameObject {
        val w = g.actor(WHALE, slot, size, dt)
        w.place(x, y, z)
        w.yaw = yaw
        w.pitch = .044f * sin(.56f * t + slot)
        w.roll = .058f * sin(.35f * t + slot)
        return w
    }

    private fun captive() {
        val side = ramp(t, 171f, 180f)
        val near = ramp(t, 185f, 200f)
        val pass = pulse(t, 168f, 171.6f, 172.6f, 175f)
        val w = whale(
            GameKun.LENGTH,
            51f * sin((t - 183f) * .109f) * side,
            -62f + 47f * side + 68f * pass + 9f * sin(t * .38f),
            -326f + 79f * side + 58f * near,
            .11f + 1.43f * side + .08f * sin(t * .36f)
        )
        w.roll = .12f * sin(.43f * t)
        irons(w, 4)
    }

    private fun irons(w: GameObject, count: Int, broken: Boolean = false) {
        if (!broken) captiveWhale = w
        for (i in 0 until count) {
            val pin = g.actor(ANCHOR, i, w.size * .014f, dt)
            val s = if (i % 2 == 0) -1 else 1
            val back = when(i) { 0 -> .062f; 1 -> .070f; 2 -> .072f; else -> .018f }
            pin.attach(w, -.09f, back, -.38f + i * .22f)
            val chain = g.actor(CHAIN, i, w.size * .0037f, dt)
            if (broken) {
                val swing = sin(t * 1.31f + i * 1.47f)
                chain.x2 = pin.x + s * (5.17f + 1.8f * swing)
                chain.y2 = pin.y + 3.19f + 2.2f * cos(t + i)
                chain.z2 = pin.z - 5.83f + 1.37f * swing
            } else {
                // Keep the cables in station order as the convoy banks. The
                // same boats that were once flying behind the chain ends now
                // carry the load. Their keels occupy y=-.117 at station .16.
                val lane = i - .5f * (count - 1)
                val heave = t * .27f + i * 1.27f
                val tug = g.actor(SHIP, 3 + i, 18.5f + 1.5f * i, dt)
                tug.place(pin.x + lane * 24f + 4.7f * sin(t * .21f),
                    pin.y + 67f + 3.8f * sin(heave) + 4f * s,
                    pin.z - 56f - 5.4f * cos(heave))
                tug.yaw = 1.14f + .19f * sin(heave * .62f)
                tug.pitch = .05f * cos(heave)
                tug.roll = -.034f * lane + .025f * sin(heave)
                chain.attach(tug, 0f, -.108f, .16f)
                chain.x2 = chain.x
                chain.y2 = chain.y
                chain.z2 = chain.z
            }
            chain.place(pin.x, pin.y, pin.z)
        }
    }

    /** The near winch is a separate, destructible tow. If the whale is off
     * camera, lead the hawser down through the cloud under the cruiser. */
    fun winch(line: GameObject, side: Float) {
        val host = captiveWhale
        if (host == null) {
            line.x2 = 19f * side
            line.y2 = -32f
            line.z2 = -12f
            return
        }
        val hawse = g.actor(ANCHOR, 5, host.size * .014f, dt)
        hawse.fastenedTo = line.fastenedTo
        hawse.attach(host, -.147f, .051f, -.281f)
        line.x2 = hawse.x
        line.y2 = hawse.y
        line.z2 = hawse.z
    }

    private fun wound(w: GameObject) {
        // Patch vertices share the rib and pectoral weights of the back.
        // The origin is the actual left skin, under the oldest chain.
        val scar = g.actor(WOUND, 0, .060f * w.size, dt)
        scar.attach(w, -.20782f, -.024f, -.19f)
        scar.yaw = w.yaw
        scar.pitch = w.pitch
        scar.roll = w.roll
    }

    private fun frameEye(w: GameObject, close: Float, offset: Float, angle: Float) {
        val far = 1f - close
        val range = 19.9f + 107f * far
        val pan = far * (offset + 12f * sin(.213f * t)) + close * range * (-.182f + .033f * sin(t * .47f))
        val lift = range * (.123f + .035f * sin(t * .6f) - .16f * far)
        GameKun.broadside(w, pan, lift, range, angle * far + close * (.133f + .031f * cos(.51f * t)))
    }

    private fun eye(close: Float, offset: Float) {
        val w = whale(GameKun.LENGTH, 0f, 0f, 0f, GameKun.SIDE)
        frameEye(w, close, 40f * offset, .083f)
    }

    /** One continuous track. The juvenile crosses first. The adult surfaces
     * behind it and crosses our heading. Its eye fills the upper left, the
     * shoulder and the long pectoral fin follow well after the muzzle leaves.
     * Distance is measured to the cornea, not to the origin inside the rib cage. */
    private fun passage(): GameObject {
        val rise = ramp(t, 562f, 578f)
        val glide = ramp(t, 571f, 585f)
        val close = ramp(t, 584f, 598.7f)
        val pass = ramp(t, 604.2f, 621f)
        val shoulder = ramp(t, 612f, 639f)
        val breathe = sin(.42f * t)
        val near = close - pass
        val range = 158f - 64f * rise - 9f * glide - 66.2f * close + 74f * pass +
            71f * shoulder + 1.03f * near * cos(.69f * t)
        val x = (1.43f - 1.29f * rise - .491f * glide + .181f * close -
            .286f * pass + (.031f + .013f * near) * sin(.49f * t)) * range - 145f * shoulder
        val y = range * (-1.36f + 1.38f * rise + .106f * glide + .031f * breathe -
            .214f * pass + .172f * shoulder)
        val tilt = .352f - .31f * rise + .07f * close + .073f * pass -
            .104f * shoulder + .024f * cos(t * .41f)
        val w = whale(GameKun.LENGTH, 0f, 0f, 0f, GameKun.SIDE)
        GameKun.broadside(w, x, y, range, tilt)
        // The shoulder shot continues into migration. Attach props after
        // composing the two arcs so nothing slips over the skin.
        if (t <= 610f) {
            irons(w, 2, true)
            wound(w)
        }
        if (t in 574f..580f) follow(w, 32, "望向鲸眼 · 听它回应")
        if (t in 593f..606f) follow(w, 33, "凝望鲸眼")
        return w
    }

    private fun ascent() {
        val u = ramp(t, 501f, 515f)
        val clear = ramp(t, 533f, 548f)
        val w = whale(GameKun.LENGTH, u * 152f, -162f + 161f * u - clear * 106f, -306f + 121f * u,
            .07f + .93f * u)
        w.pitch = .54f + .21f * cos(.27f * t)
        irons(w, 2, true)
        if (t in 537.4f..543.5f) follow(w, 30, "跟随蓝光 · 回应鲸歌")
    }

    private fun follow(w: GameObject, key: Int, prompt: String, scar: Boolean = false) {
        val glint = g.actor(WAKE, 3, .1f, dt)
        when {
            scar -> glint.attach(w, -.212f, -.024f, -.19f)
            w.slot == 0 -> glint.attach(w, GameKun.EYE_X - .003f, GameKun.EYE_Y + .002f, GameKun.EYE_Z)
            else -> GameKun.call(glint, w)
        }
        glint.size = (-glint.z * .0043f).coerceIn(.015f, .35f)
        glint.x2 = glint.x + glint.size * 1.8f
        glint.y2 = glint.y + glint.size * .5f
        glint.z2 = glint.z + glint.size * 3f
        glint.trail = if (key == 33) .46f else 1f
        g.listen(glint, key, dt, prompt)
    }

    private fun migration(s: Float) {
        val flock = ramp(s, 121f, 135f)
        val wingPass = pulse(s, 64f, 91f, 112f, 128f)
        val join = ramp(s, 9f, 36f)
        val x = -93f + 151f * wingPass + 56f * sin(s * .068f) + 103f * flock
        val y = 25f + 22f * sin(s * .117f) + 22f * wingPass + 12f * flock
        val z = -225f - 27f * cos(s * .093f) + 34f * wingPass -
            17.7f * pulse(s, 18f, 36f, 47f, 61f) - 23.6f * pulse(s, 63f, 81f, 117f, 132f) -
            13.1f * ramp(s, 128f, 151f)
        val yaw = 1.29f + .184f * sin(s * .126f) + .12f * wingPass
        val pitch = .118f * sin(s * .128f) + .093f * flock
        if (s < 36f) {
            val w = passage()
            w.place(w.x + (x - w.x) * join, w.y + (y - w.y) * join, w.z + (z - w.z) * join)
            w.yaw += (yaw - w.yaw) * join
            w.pitch += (pitch - w.pitch) * join
            w.roll = join * .091f * sin(.225f * s)
            irons(w, 2, true)
            wound(w)
        } else {
            val w = whale(GameKun.LENGTH, x, y, z, yaw)
            w.pitch = pitch
            w.roll = .091f * sin(.225f * s)
            irons(w, 2, true)
            wound(w)
        }

        // Individual calves catch up, cross the sun, then fall back behind the lead whale.
        if (s < 11f) return
        val call = (s / 13f).toInt()
        val lead = call % 5
        val speak = s in 19f..123f && s % 13f > 2f
        val swing = GamePod.river(s)
        val vx = (GamePod.river(s + .1f) - GamePod.river(s - .1f)) * 5f
        for (i in 0..6) {
            val entry = 11f + i * 3.35f
            if (s < entry) continue
            val f = s * (.22f + .018f * i) + i * 2.43f
            val show = if (lead == i) pulse(s % 13f, 0f, 3f, 10f, 13f) *
                pulse(s, 14f, 18f, 126f, 129f) else 0f
            val calf = g.actor(WHALE, i + 1, 13.5f + (i % 3) * 2.7f, dt)
            GamePod.migration(calf, s, show, flock, swing, vx)
            if (i == lead && speak) {
                val line = g.actor(WAKE, 3, max(.01f, .48f * show), dt)
                GameKun.call(line, calf)
                line.x2 = calf.x + 2f * sin(f)
                line.y2 = calf.y + cos(f)
                line.z2 = calf.z + 14f
                line.trail = show
                g.listen(line, call, dt, "跟随领航幼鲸 · 聆听鲸歌")
            }
        }
    }
}
