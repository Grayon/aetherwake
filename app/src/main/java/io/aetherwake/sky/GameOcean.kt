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
            t in 96.2f..108.2f -> {
                val appear = ramp(t, 96.2f, 99f)
                val vanish = ramp(t, 105f, 108.2f)
                val env = appear * (1f - vanish)
                val recede = 1f - env
                val distMul = 1f + 1.35f * recede
                val bx = -87f + (t - 99f) * 24f
                val by = 70f - 3.2f * (t - 99f)
                val w = whale(
                    GameKun.LENGTH * (.06f + .94f * env),
                    bx * distMul,
                    by * distMul + 28f * recede,
                    -224f * distMul,
                    -1.289f
                )
                w.pitch = .095f + .14f * (1f - appear) - .12f * vanish
                // Roll above the convoy so the near fin clears both the
                // towing ships and the last two floating crags.
                w.roll -= .29f
            }
            t in 162.1f..214f -> captive()
            t in 214f..328.6f -> {
                val depart = ramp(t, 323.6f, 328.6f)
                val scaleMul = .10f + .90f * (1f - depart)
                val w = whale(GameKun.LENGTH * scaleMul, 44f * sin(.083f * t), -61f + 19f * cos(.142f * t), -192f, 1.25f)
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
                        w.y + (-44f + 15f * sin(t * .25f) - w.y) * stern - 85f * depart,
                        w.z - 131f * depth - 380f * depart)
                    w.yaw += (.22f * sin(t * .39f) - w.yaw) * stern
                }
                val activeSpan = 4f - ramp(t, 224f, 228.5f) - ramp(t, 311f, 315.5f)
                irons(w, if (t <= 224f) 4 else if (t < 311f) 3 else 2,
                    tugScale = scaleMul, spanCount = activeSpan, trackCaptive = t < 326f)
                if (t > 224f && t <= 228.5f) peelTug(w, 3, 4f, ramp(t, 224f, 228.5f))
                if (t in 311f..315.5f) peelTug(w, 2, 3f, ramp(t, 311f, 315.5f))
            }
            t in 341f..361.5f -> {
                val appear = ramp(t, 341f, 344.5f)
                val vanish = ramp(t, 357.5f, 361.5f)
                val env = appear * (1f - vanish)
                val u = ramp(t, 344f, 358f)
                val w = whale(
                    GameKun.LENGTH * (.08f + .92f * env),
                    -67f + 79f * u - 34f * (1f - appear) + 26f * vanish,
                    17f - 52f * u + 24f * (1f - appear) - 75f * vanish,
                    -232f - 72f * u - 340f * (1f - appear) - 380f * vanish,
                    1.27f * (1f - u)
                )
                w.pitch = .41f * u + .18f * vanish
            }
            t in 482.5f..499.2f -> {
                // The nose intersects the weakened boiler at 489.5 s, then the flukes clear it.
                val appear = ramp(t, 482.5f, 485f)
                val vanish = ramp(t, 496.8f, 499.2f)
                val env = appear * (1f - vanish)
                val lift = t - 489.5f
                val w = whale(
                    GameKun.LENGTH * (.15f + .85f * env),
                    -2.2f + lift,
                    -220.60f + 68f * lift,
                    -115f - 140f * vanish,
                    0f
                )
                w.pitch = 1.94f
                w.roll = .12f
            }
            t in 499.6f..550.4f -> ascent()
            t in 550.5f..610f -> {
                if (t <= 571.2f) {
                    val appear = ramp(t, 550.5f, 553.8f)
                    val vanish = ramp(t, 567.5f, 571.2f)
                    val env = appear * (1f - vanish)
                    val p = ramp(t, 553f, 568f)
                    val w = whale(
                        17f * (.10f + .90f * env),
                        -29f + 58f * p - 26f * (1f - appear) + 34f * vanish,
                        -17f + 35f * p - 28f * (1f - appear) + 26f * vanish,
                        -54f + 22f * sin(3.14159f * p) - 64f * (1f - appear) - 68f * vanish,
                        -.77f + .51f * p,
                        1
                    )
                    w.pitch = .53f * p + .07f
                    w.roll = -.26f * cos(.8f * t)
                    if (t in 557f..564f) follow(w, 31, "注视蓝光 · 跟随鲸犊")
                }
                if (t >= 562f) passage()
            }
            t in 610f..<780f -> migration(t - 610f)
            t in 866.8f..923.5f -> polarPod()
            t >= 965f -> migration((t - 965f) * 1.15f + 121f, ramp(t, 965f, 968.8f))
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
        val appear = ramp(t, 162.1f, 166f)
        val recede = 1f - appear
        val scaleMul = .12f + .88f * appear
        val side = ramp(t, 171f, 180f)
        val near = ramp(t, 185f, 200f)
        val pass = pulse(t, 168f, 171.6f, 172.6f, 175f)
        val w = whale(
            GameKun.LENGTH * scaleMul,
            51f * sin((t - 183f) * .109f) * side,
            -62f + 47f * side + 68f * pass + 9f * sin(t * .38f) - 95f * recede,
            -326f + 79f * side + 58f * near - 390f * recede,
            .11f + 1.43f * side + .08f * sin(t * .36f)
        )
        w.roll = .12f * sin(.43f * t)
        irons(w, 4, tugScale = scaleMul)
    }

    private fun irons(
        w: GameObject,
        count: Int,
        broken: Boolean = false,
        tugScale: Float = 1f,
        spanCount: Float = count.toFloat(),
        trackCaptive: Boolean = true
    ) {
        if (!broken && trackCaptive) captiveWhale = w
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
                val lane = i - .5f * (spanCount - 1f)
                val heave = t * .27f + i * 1.27f
                val tug = g.actor(SHIP, 3 + i, (18.5f + 1.5f * i) * tugScale, dt)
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

    /** When a tow cable snaps free, its tugboat climbs and peels away into the clouds. */
    private fun peelTug(w: GameObject, i: Int, spanBefore: Float, peel: Float) {
        val s = if (i % 2 == 0) -1 else 1
        val back = when(i) { 0 -> .062f; 1 -> .070f; 2 -> .072f; else -> .018f }
        val mount = GameObject(-1, ANCHOR, .1f)
        mount.attach(w, -.09f, back, -.38f + i * .22f)
        val lane = i - .5f * (spanBefore - 1f)
        val heave = t * .27f + i * 1.27f
        val tug = g.actor(SHIP, 3 + i, (18.5f + 1.5f * i) * (.08f + .92f * (1f - peel)), dt)
        tug.place(
            mount.x + lane * 24f + 4.7f * sin(t * .21f) + (lane * 18f + 22f * s) * peel,
            mount.y + 67f + 3.8f * sin(heave) + 4f * s + 56f * peel,
            mount.z - 56f - 5.4f * cos(heave) - 105f * peel
        )
        tug.yaw = 1.14f + .19f * sin(heave * .62f) + .35f * s * peel
        tug.pitch = .05f * cos(heave) + .24f * peel
        tug.roll = -.034f * lane + .025f * sin(heave) + .42f * s * peel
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

    /** Free northern pod escort in Chapter 8 (北溟). The liberated Kun carries only snapped chains. */
    private fun polarPod() {
        val s = t - 866.8f
        val appear = ramp(t, 866.8f, 871.2f)
        val vanish = ramp(t, 919.5f, 923.5f)
        val env = appear * (1f - vanish)
        val recede = 1f - env
        val scaleMul = .08f + .92f * env
        val traverse = ramp(t, 868f, 922f)
        val w = whale(
            GameKun.LENGTH * scaleMul,
            -44f + 84f * traverse + 16f * sin(.16f * s),
            -64f + 9f * sin(.21f * s) - 68f * recede,
            -236f - 14f * cos(.14f * s) - 270f * recede,
            1.34f + .10f * sin(.15f * s)
        )
        w.pitch = .08f * sin(.19f * s) - .18f * vanish
        w.roll = .07f * sin(.23f * s)
        irons(w, 2, broken = true)
        wound(w)

        val song = pulse(t, 904.8f, 907.8f, 915.8f, 919.2f)
        for (i in 1..3) {
            val calfAppear = ramp(t, 867.4f + (i - 1) * .9f, 871.6f + (i - 1) * .9f)
            val calfEnv = calfAppear * (1f - vanish)
            val calfRecede = 1f - calfEnv
            val lane = i - 2
            val phase = .32f * s + i * 1.9f
            val baseX = lane * 26f + 3.4f * sin(phase)
            val baseY = -12.5f + 2.6f * cos(.83f * phase) - (i % 2) * 3.2f
            val baseZ = -63f - i * 4.5f + 3.2f * sin(.71f * phase)
            val leadSong = if (i == 1) song else 0f
            val cx = baseX + (-9f - baseX) * leadSong
            val cy = baseY + (-5.2f - baseY) * leadSong - 38f * calfRecede
            val cz = baseZ + (-38f - baseZ) * leadSong - 115f * calfRecede
            val calf = whale((13.8f + 1.6f * i) * (.08f + .92f * calfEnv), cx, cy, cz, .14f * cos(phase) + .08f * lane, i)
            calf.pitch = .11f * sin(phase) - .22f * vanish + .14f * leadSong
            calf.roll = .16f * sin(.74f * phase)
            if (i == 1 && t in 906.8f..915.5f) follow(calf, 35, "凝望掉队幼鲸 · 校准入海航向")
        }
    }

    private fun frameEye(w: GameObject, close: Float, offset: Float, angle: Float) {
        val far = 1f - close
        val range = 19.9f + 107f * far
        val pan = far * (offset + 12f * sin(.213f * t)) + close * range * (-.182f + .033f * sin(t * .47f))
        val lift = range * (.123f + .035f * sin(t * .6f) - .16f * far)
        GameKun.broadside(w, pan, lift, range, angle * far + close * (.133f + .031f * cos(.51f * t)))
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
        val appear = ramp(t, 499.6f, 504.2f)
        val vanish = ramp(t, 547.2f, 550.4f)
        val env = appear * (1f - vanish)
        val u = ramp(t, 501f, 515f)
        val clear = ramp(t, 533f, 548f)
        val w = whale(
            GameKun.LENGTH * (.10f + .90f * env),
            u * 152f + 68f * vanish,
            -162f + 161f * u - clear * 106f - 165f * (1f - appear) - 125f * vanish,
            -306f + 121f * u - 240f * (1f - appear) - 230f * vanish,
            .07f + .93f * u
        )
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

    private fun migration(s: Float, podEmerge: Float = 1f) {
        val recede = 1f - podEmerge
        val distMul = 1f + 2.1f * recede
        val scaleMul = .10f + .90f * podEmerge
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
            val w = whale(GameKun.LENGTH * scaleMul, x * distMul, y * distMul, z * distMul, yaw)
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
            val calf = g.actor(WHALE, i + 1, (13.5f + (i % 3) * 2.7f) * scaleMul, dt)
            GamePod.migration(calf, s, show, flock, swing, vx)
            if (recede > 0f) calf.place(calf.x * distMul, calf.y * distMul, calf.z * distMul)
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
