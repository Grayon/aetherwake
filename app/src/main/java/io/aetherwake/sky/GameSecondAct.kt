package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * Second act, 16:37–35:00. Every cue is relative to a chapter boundary so that straight
 * flight, chapter select and retries all enter on the same beat. All targets are live.
 */
internal class GameSecondAct(private val g: Game, private val text: ObjectiveText) {
    private companion object {
        val latches = Array(5) { "天锁 ${it + 1}/5 · 击落锁扣" }
        val cores = Array(5) { "天锁 ${it + 1}/5 · 击碎锁芯" }
    }

    private val s get() = g.chapterTime
    private var dt = 0f
    private var lastChapter: GameChapter? = null
    private var previous = -1f
    private var fallenAt = Float.POSITIVE_INFINITY
    private var gates = 0
    private var nextGate = 0f

    fun sample(step: Float): Boolean {
        dt = step
        if (step == 0f || lastChapter != g.chapter) {
            lastChapter = g.chapter
            previous = -1f
            fallenAt = Float.POSITIVE_INFINITY
            gates = 0
            nextGate = 3f
        }
        terrain()
        if (g.time in 1533.5f..1561f && (fallenAt.isFinite() || g.chapter == GameChapter.CALDERA)) {
            // A whale leads the way out of the trench. Its descent bridges the cut
            // across the chapter boundary, including a fresh start at the caldera.
            val appear = ramp(g.time, 1533.5f, 1537.5f)
            val vanish = ramp(g.time, 1557.2f, 1561f)
            val env = appear * (1f - vanish)
            val recede = 1f - env
            val u = ramp(g.time, 1536f, 1558f)
            val near = pulse(g.time, 1537f, 1545f, 1549f, 1557f)
            val w = whale(
                0,
                GameKun.LENGTH * (.08f + .92f * env),
                -360f + 753f * u - 110f * (1f - appear) + 110f * vanish,
                83f - 230f * u,
                314f - 105f * near + 260f * recede,
                -1.61f
            )
            w.pitch = -.52f * near
            w.roll = .19f * sin((g.time - 1547f) * .63f)
            if (g.chapter == GameChapter.CURRENT && crossed(124f)) g.onCue(GameCue.WHALE)
        }
        val failed = when (g.chapter) {
            GameChapter.MIRROR -> { mirror(); false }
            GameChapter.FROST -> { convoy(false); false }
            GameChapter.TIDE -> { tide(); false }
            GameChapter.CITY -> { ruins(); false }
            GameChapter.CURRENT -> ray()
            GameChapter.CALDERA -> { caldera(); false }
            GameChapter.ASH -> { convoy(true); false }
            GameChapter.ZENITH -> zenith()
            GameChapter.ECLIPSE -> eclipse()
            GameChapter.HOME -> { home(); false }
            else -> false
        }
        previous = s
        return failed
    }

    private fun crossed(at: Float) = previous < at && s >= at
    private fun side(i: Int) = if (i % 2 == 0) -1f else 1f
    private fun GameObject.at(x: Float, y: Float, depth: Float) =
        place(x * Game.SLOPE_X * depth, y * Game.SLOPE_Y * depth, -depth)

    /** Rock rows keep the inner aiming cone clear, even during a bank. Each biome
     * has its own vertical motion. The last ascent climbs past the towers vertically. */
    private fun terrain() {
        val t = g.time
        if (t >= 1903f || t in 1429f..1539f) return
        val kind = when {
            t < 1197f -> ICE
            t < 1546f -> RUIN
            t < 1768f -> CINDER
            else -> RUIN
        }
        val up = t >= 1768f
        // The same row passes through the city checkpoint. Blend in absolute
        // flight time so chapter select sees exactly the same towers mid-dive.
        val city = ramp(t, 1304f, 1316f)
        val width = when {
            up -> 29f
            kind == ICE -> 24f
            kind == CINDER -> 32f
            else -> 13f + 21f * city
        }
        val strength = when {
            t < 1197f -> pulse(t, 998f, 1007f, 1193f, 1197f)
            t < 1429f -> pulse(t, 1201f, 1210f, 1416f, 1429f) * (.42f + .58f * ramp(t, 1300f, 1312f))
            t < 1546f -> 0f
            t < 1768f -> pulse(t, 1547f, 1556f, 1761f, 1768f)
            else -> pulse(t, 1768f, 1776f, 1882f, 1903f)
        }
        if (strength < .01f) return
        val n = if (up) 10 else 12
        val travel = (t - 997f) * (if (up) 9.5f else 13f) + 5f * sin(.72f * t)
        for (i in 0 until n) {
            val phase = (travel + i * 156f / n) % 156f
            val scale = strength * pulse(phase, 0f, 16f, 142f, 156f)
            if (scale < .01f) continue
            val radius = width * (.33f + .18f * sin(i * 2.17f)) * scale
            val o = g.actor(kind, i, radius * 2f, dt)
            val d = if (up) 42f + 23f * cos(i * 2.7f) else 146f - phase
            val margin = if (kind == RUIN) .97f else 1.59f
            val lane = 7f + radius * margin + max(0f, d) * .48f
            val curve = if (up) 0f else g.curveOffset(d)
            val x = lane * side(i) + curve
            val height = when {
                up -> 81f - phase
                kind == ICE -> -6f + 10f * sin(2.4f * i) + 15f * g.dive
                kind == CINDER -> GameMagma.rock(x, d, radius, i, t, g.dive)
                else -> {
                    val trench = -25f + 6f * sin(.41f * t + i)
                    val tower = -9f + 18f * sin(2.4f * i) + 13f * g.dive
                    trench + (tower - trench) * city
                }
            }
            // The sanctuary is a narrow tower. Bring it closer and turn the
            // open eyes towards the player on alternate sides of the channel.
            o.place(x, height, -d)
            o.yaw = if (kind == RUIN) -.55f * side(i) + .36f * sin(2.73f * i)
                else i * 2.13f + sin(.11f * t) * .08f
            o.roll = if (up) side(i) * .16f else .11f * cos(i * 1.34f)
            o.pitch = if (kind == ICE && i % 3 == 0) 3.14159f else .07f * sin(2.8f * i)
        }
        // A distant shelf emerges from the mist behind the obstacles.
        val opening = when {
            t < 1200f -> 1f - pulse(t, 1020f, 1044f, 1148f, 1172f)
            t < 1547f -> 0f
            else -> 1f - pulse(t, 1558f, 1582f, 1713f, 1737f) - ramp(t, 1770f, 1792f)
        }
        val shelf = 1f - (if (t < 1100f) .56f else .42f) * opening
        for (i in 0..3) {
            val drift = cos(t * .074f + i)
            val o = g.actor(kind, 16 + i, (74f + 26f * drift) * strength * shelf, dt)
            val d = (204f + 48f * sin(t * .063f + 3.2f * i)) * shelf
            val curve = if (up) 0f else g.curveOffset(d) * 1.2f
            val x = (76f * (i - 1.5f) + curve) * shelf
            val y = if (kind == CINDER) GameMagma.rock(x, d, o.size * .5f, 16 + i, t, g.dive)
                else (-45f - 24f * drift) * shelf
            o.place(x, y, -d)
            o.yaw = 2f * i
            o.roll = .14f * sin(1.4f * i) + .039f * opening * sin(.83f * t + 1.4f * i)
        }
    }

    /** Signed half-lane sweep. The same beam segment drives the telegraph and hit test.
     * Breaking a live emitter during the warning immediately cancels its attack. */
    private fun sweep(
        source: GameObject, slot: Int, age: Float, safe: Float, width: Float = .42f,
        windup: Float = 2.4f, duration: Float = 1.55f
    ) {
        if (source.expired || age < 0f || age > windup + duration) return
        val charge = ramp(age, 0f, windup)
        val p = ((age - windup) / duration).coerceIn(0f, 1f)
        val line = g.actor(BEAM, slot, width * (.25f + .75f * charge), dt)
        source.atEmitter { x, y, z -> line.place(x, y, z) }
        line.x2 = safe * (-2.4f + 2.63f * ease(p))
        line.y2 = -.44f + .16f * sin(p * 3.14159f)
        line.z2 = g.dragon.z
        line.flash = charge
        line.trail = pulse(p, 0f, .12f, .88f, 1f)
        g.evadeSide = safe
        if (crossed(s - age + windup)) g.onCue(GameCue.SHOT)
        if (line.trail > .18f && abs(g.dragon.x - line.x2) < .23f + .5f * line.size &&
            abs(g.dragon.y - line.y2) < .58f + .5f * line.size && line.fired == 0) {
            line.fired++
            g.hurt()
        }
    }

    /** Three staggered ranks bank inward and peel away. A live leader launches a fish
     * at the moving calf. Its wingmen aim at the pilot's position at launch. */
    private fun kites(start: Float, count: Int, sign: Float, calf: GameObject? = null, near: Boolean = false) {
        val age = s - start
        if (age !in 0f..10f) return
        val stamp = (g.chapter.start + start).toInt()
        for (i in 0 until count) {
            val row = i / 3
            val lane = i % 3 - 1
            val p = (age - row * .83f - abs(lane) * .22f) / 7.8f
            if (p !in 0f..1f) continue
            val side = if (row == 1) -sign else sign
            val entry = 1f - ramp(p, 0f, .36f)
            val breakaway = ramp(p, .66f, .98f)
            val x = side * (.32f + .84f * entry - .77f * p + .32f * lane) + breakaway * (lane + side * 1.7f)
            val y = .46f - .46f * row + abs(lane) * .19f + .19f * sin(g.time + lane) +
                .3f * entry + .94f * breakaway
            val depth = 10.4f + (if (near) 9.8f else 21f) * (1f - ramp(p, -.06f, .74f)) + 1.2f * abs(lane)
            val kiteEnv = ramp(p, -.01f, .08f) * (1f - .90f * ramp(p, .86f, 1f))
            val o = g.actor(DRONE, ((start.toInt() / 5) % 4) * 10 + i,
                (if (near) 1.3f else 2.25f) * kiteEnv.coerceAtLeast(.02f), dt,
                if (lane == 0 && !near) 2 else 1, stamp)
            o.at(x, y, depth)
            o.roll = side * (.24f + .18f * sin(9f * p) - 1.04f * breakaway)
            o.yaw = 3.14f - x * .39f
            o.pitch = -.29f * entry + .58f * breakaway
            o.trail = .2f + .8f * ramp(p, .32f, .69f)
            if (p in .23f.. .8f) g.target(o)
            if (o.expired || o.fired != 0) continue
            if (lane == 0 && p > .22f) {
                o.fired++
                if (calf != null) g.torpedo(o, calf) else g.fire(o, row == 0)
            } else if (lane == 1 && row == 0 && p > .49f) {
                o.fired++
                g.fire(o)
            }
        }
    }

    private fun whale(slot: Int, size: Float, x: Float, y: Float, depth: Float, yaw: Float): GameObject {
        val w = g.actor(WHALE, slot, size, dt)
        w.place(x, y, -depth)
        w.pitch = .07f * sin(.53f * s + slot)
        w.yaw = yaw
        w.roll = .083f * cos(.37f * s + slot)
        return w
    }

    private fun mirror() {
        if (crossed(4f) || crossed(83f)) g.onCue(GameCue.WHALE)
        if (s < 26.5f) {
            val dive = ramp(s, 6f, 21f)
            val vanish = ramp(s, 21.5f, 26.5f)
            val w = whale(
                0,
                GameKun.LENGTH * (.08f + .92f * (1f - vanish)),
                -67f + 128f * dive,
                17f - 247f * dive - 130f * vanish,
                313f - 77f * dive + 60f * ramp(s, 12f, 18f) + 180f * vanish,
                -.77f + .93f * dive
            )
            w.pitch = -.92f * pulse(s, 3f, 12f, 17f, 23f) - .35f * vanish
            w.roll = -.54f * dive
        }
        when {
            s < 10f -> g.instruction = "追随巨鲸 · 潜入镜海"
            s < 22f -> g.instruction = "自动闪避电弧 · 准备反击"
            s < 40f -> g.instruction = "扫过发光触须 · 阻断蓄能"
            s < 65f -> g.instruction = "追击冰隙中的扑翼机"
            s < 83f -> g.instruction = "拦截来弹 · 追上鲸犊"
        }
        // The first two electric discharges have no lock. The third can be interrupted.
        for (i in 0..2) {
            val age = s - (10f + i * 7.5f)
            if (age !in 0f..7.55f) continue
            val o = g.actor(JELLY, 10, (10f * pulse(age, -.02f, 2f, 6.1f, 7.6f)).coerceAtLeast(.05f), dt,
                if (i == 2) 4 else 0, i)
            o.at(side(i) * .65f, .44f + .17f * cos(age), 56f - 3.3f * age)
            o.roll = -.24f * side(i)
            if (i == 2 && age > .8f) g.target(o)
            sweep(o, i, age - 1.35f, -side(i), .41f, 3f)
        }
        kites(30f, 3, 1f)
        kites(37f, 6, -1f)
        kites(47f, 6, 1f)
        kites(54f, 3, -1f)
        kites(61f, 8, 1f)
        medusae(70f, 4, 0)
        medusae(80f, 5, 1)
        if (s >= 78.5f) {
            val appear = ramp(s, 78.5f, 83f)
            val recedeIn = 1f - appear
            val u = ramp(s, 82f, 98f)
            val calf = whale(
                1,
                13f * (.08f + .92f * appear),
                16f - 18f * u + 22f * recedeIn,
                8f - 12.6f * u + 14f * recedeIn,
                68f - 50f * u + 75f * recedeIn,
                .72f - .93f * u
            )
            calf.pitch *= 1f - u
            calf.roll *= 1f - u
            if (s > 89f) listen(calf, 20, 1.35f)
        }
    }

    private fun convoy(ash: Boolean) {
        val endAt = if (ash) 109.8f else 104.8f
        val leaveStart = if (ash) 100f else 95f
        val leave = ramp(s, leaveStart, endAt)
        val chase = sin(s * (if (ash) .31f else .21f))
        val calfFade = ramp(s, endAt - 4.5f, endAt)
        val calf = if (s < endAt) {
            whale(
                1,
                13f * (.06f + .94f * (1f - calfFade)),
                3.2f * chase - 2f * (1f - ramp(s, 0f, 4f)) + 16f * calfFade,
                -4.6f + .48f * sin(.66f * s) + 7f * leave + 28f * calfFade,
                18f + 2f * sin(.29f * s) + 41f * leave + 96f * calfFade,
                -.21f * cos(.31f * s)
            ).also {
                it.roll = .28f * chase
                it.pitch = .17f * sin(.7f * s) + .44f * leave
            }
        } else null
        if (crossed(1f) || crossed(94f)) g.onCue(GameCue.WHALE)
        if (s in 73.5f..<endAt) {
            val appear = ramp(s, 73.5f, 79.5f)
            val vanish = ramp(s, endAt - 6.8f, endAt)
            val env = appear * (1f - vanish)
            val join = ramp(s, 77f, 102f)
            val w = whale(
                0,
                GameKun.LENGTH * (.06f + .94f * env),
                -278f + 333f * join - 95f * (1f - appear) + 125f * vanish,
                92f - 91f * join + 55f * (1f - appear) + 145f * vanish,
                339f - 43f * join + 320f * (1f - appear) + 380f * vanish,
                -1.50f + .43f * join
            )
            w.pitch += .09f + .31f * leave
        }
        g.instruction = when {
            leave > .01f -> "鲸犊脱险 · 回到鲸群"
            s < 14f -> "击落追向鲸犊的鱼雷"
            ash -> "摧毁发射台 · 护住鲸犊"
            else -> "击落领机 · 阻止鱼雷发射"
        }
        if (leave > .01f && calf != null && calfFade < .25f) listen(calf, if (ash) 22 else 21, 1.3f)
        if (ash) {
            kites(5f, 3, -1f, calf)
            kites(24f, 6, 1f, calf)
            kites(45f, 6, -1f, calf)
            kites(60f, 3, 1f, calf)
            kites(78f, 6, -1f, calf)
            kites(89f, 6, 1f, calf)
            val wave = (s / 11f).toInt()
            if (wave in 0..8) {
                val age = s - wave * 11f
                val count = if (wave < 2) 2 else if (wave % 2 == 0) 4 else 3
                for (i in 0 until count) {
                    val u = age - i * .9f
                    if (u !in 0f..8f) continue
                    val x = (.58f + .16f * cos(s * .7f + i)) * side(i + wave)
                    val y = (if (i < 2) .29f else .76f) + .09f * sin(s + i)
                    val tube = g.actor(TURRET, 20 + i, 3.2f * pulse(u, -.1f, 1f, 6f, 8.1f),
                        dt, 3, wave)
                    tube.at(x, y, 48f - 2f * u)
                    tube.roll = s * .43f + i
                    if (u > .4f && u < 6f) g.target(tube)
                    if (tube.fired == 0 && u > .8f && !tube.expired && calf != null) {
                        tube.fired = 1
                        g.torpedo(tube, calf)
                    }
                    if (tube.fired == 1 && u > 4f && !tube.expired && calf != null) {
                        tube.fired = 2
                        g.torpedo(tube, calf)
                    }
                }
            }
        } else {
            kites(3f, 3, -1f, calf)
            kites(11f, 3, 1f, calf)
            kites(19f, 6, -1f, calf)
            kites(27f, 6, 1f, calf)
            kites(34f, 3, -1f, calf)
            kites(40f, 6, 1f, calf)
            kites(49f, 6, -1f, calf)
            kites(56f, 6, 1f, calf)
            kites(64f, 3, 1f, calf)
            kites(72f, 6, -1f, calf)
            kites(79f, 6, 1f, calf)
            kites(86f, 6, -1f, calf)
        }
    }

    /** A family of drifting siphonophores. The middle bell starts to charge, and
     * only a surviving bell gets to complete the sweep. */
    private fun medusae(start: Float, count: Int, shape: Int) {
        val age = s - start
        if (age !in 0f..11f) return
        val leader = count / 2
        val sign = side(shape)
        for (i in 0 until count) {
            val lane = i - (count - 1) * .5f
            val p = (age - abs(lane) * .33f) / 9.6f
            if (p !in 0f..1f) continue
            val drift = sin(s * .85f + i)
            val x: Float
            val y: Float
            when (shape % 3) {
                0 -> {
                    x = lane * .32f + .1f * sin(.42f * s)
                    y = .6f - abs(lane) * .42f + .16f * drift
                }
                1 -> {
                    x = lane * .31f + .08f * drift
                    y = .49f * side(i) + .19f * sin(.47f * s)
                }
                else -> {
                    val a = 6.2831853f * i / count + p * 1.81f
                    x = .79f * cos(a)
                    y = .69f * sin(a)
                }
            }
            val advance = ramp(p, 0f, .75f)
            val rise = ramp(p, .72f, 1f)
            val lead = i == leader
            val bellEnv = ramp(p, -.01f, .13f) * (1f - .90f * ramp(p, .85f, 1f))
            val bell = g.actor(JELLY, (shape % 2) * 8 + i,
                (if (lead) 7f else 4.7f) * bellEnv.coerceAtLeast(.02f), dt,
                if (lead) 6 else 2, (g.chapter.start + start).toInt())
            bell.at(x + sign * rise * .54f, y + 1.85f * rise - 1.18f * (1f - ramp(p, 0f, .21f)),
                55f - 32f * advance + abs(lane) * 2f)
            bell.roll = .17f * drift - sign * rise * .8f
            bell.yaw = .46f * s + i
            if (p in .13f.. .82f) g.target(bell)
            if (lead) {
                sweep(bell, 2, age - 2.1f, sign)
            } else if ((i == 0 || i == count - 1) && p > .48f && bell.fired == 0) {
                bell.fired++
                g.fire(bell)
            }
        }
    }

    private fun tide() {
        g.instruction = when {
            s < 16f -> "瞄准伞心 · 打断电弧"
            s < 44f -> "击落带电的水母"
            s < 72f -> "穿过潮汐 · 避开触须"
            else -> "驱散水母群 · 下潜"
        }
        // A bioluminescent school on the far side of the trench.
        val school = pulse(s, 0f, 4f, 104f, 110f)
        for (i in 0..6) {
            val u = (s * .043f + i * .28f) % 1f
            val scale = school * pulse(u, 0f, .12f, .85f, 1f)
            if (scale < .01f) continue
            val bell = g.actor(JELLY, 20 + i, (17f + 7f * sin(i * 2.4f)) * scale, dt)
            bell.place(52f * sin(.07f * s + i * 3.56f), -51f + 105f * u, -95f - i * 5f)
            bell.roll = .42f * cos(s * .32f + i)
        }
        medusae(3f, 3, 0)
        medusae(13f, 5, 1)
        medusae(22f, 6, 2)
        medusae(31f, 4, 3)
        medusae(39f, 6, 4)
        medusae(48f, 7, 5)
        medusae(58f, 5, 6)
        medusae(66f, 5, 7)
        medusae(74f, 8, 8)
        medusae(84f, 6, 9)
        medusae(93f, 6, 10)
        if (s >= 99f) {
            val u = ramp(s, 99f, 110f)
            val escape = ramp(s, 104.5f, 109.8f)
            val shadowScale = (u * (1f - .92f * escape)).coerceAtLeast(.001f)
            val shadow = g.actor(RAY, 0, 61f * shadowScale, dt)
            shadow.place(78f - 126f * u - 83f * escape, 26f - 61f * u - 69f * escape, -92f - 110f * escape)
            shadow.yaw = 1.16f
            shadow.roll = -.47f * u
            shadow.pitch = -.65f * u
        }
    }

    /** Chain mines over the submerged street. The chain goes slack before each
     * surviving mine rises and fires. Volcanic vents launch a faster second shot. */
    private fun mines(start: Float, lanes: Int, layout: Int, hot: Boolean = false) {
        val age = s - start
        if (age !in 0f..9.7f) return
        for (i in 0 until lanes) {
            val u = age - i * .26f
            if (u !in 0f..8f) continue
            val f = i.toFloat() / (lanes - 1)
            val rise = ramp(u, 0f, 1.8f)
            val rush = ramp(u, 5.1f, 8f)
            val d = 56f - 27f * ramp(u, 0f, 4.8f) - 18f * rush
            val x = (.5f - f) * 1.65f * side(layout) + .05f * sin(s + i)
            val y = when (layout % 4) {
                0 -> .53f * side(i)
                1 -> .69f * sin(4.7f * f + .33f * s)
                2 -> (f - .5f) * 1.36f * side(layout / 2)
                else -> abs(f - .5f) * 2f - .34f
            }
            val slot = 16 + (layout % 2) * 8 + i
            val mineEnv = ramp(u, -.01f, 1f) * (1f - .90f * ramp(u, 6.9f, 8f))
            val mine = g.actor(ANCHOR, slot, (if (hot) 3.5f else 2.77f) * mineEnv.coerceAtLeast(.02f),
                dt, if (hot) 3 else 2, (g.chapter.start + start).toInt())
            if (mine.expired) continue
            mine.at(x + side(i) * rush * .42f,
                y + .07f * cos(s * 1.45f + i) - 1.7f * (1f - rise) + rush * 1.31f, d)
            mine.roll = u * .78f * side(i)
            if (u in .89f..6.8f) g.target(mine)
            if (u < 5.7f) {
                val tether = g.actor(CHAIN, slot, .21f, dt)
                tether.fastenedTo = mine
                tether.place(mine.x, mine.y, mine.z)
                tether.x2 = mine.x + side(i) * 1.6f
                tether.y2 = mine.y - 21f * (1f - ramp(u, 4.9f, 5.7f))
                tether.z2 = mine.z - 1.6f
            }
            if (mine.fired == 0 && u > 3.1f) {
                mine.fired++
                g.fire(mine, !hot)
            }
            if (hot && mine.fired == 1 && u > 5.2f) {
                mine.fired++
                g.fire(mine)
            }
        }
    }

    private fun ruins() {
        g.instruction = when {
            s < 17f -> "在水雷脱链前将它击碎"
            s < 53f -> "扫清沉城中的雷阵"
            s < 84f -> "追踪水母 · 避开电弧"
            else -> "清出通往深海的航道"
        }
        mines(4f, 4, 0)
        mines(12f, 5, 1)
        mines(20f, 6, 2)
        kites(29f, 6, 1f)
        mines(36f, 7, 3)
        mines(44f, 8, 4)
        medusae(52f, 4, 2)
        medusae(61f, 5, 3)
        mines(70f, 7, 5)
        mines(78f, 6, 6)
        kites(85f, 6, -1f)
        mines(93f, 8, 7)
        if (s >= 95.5f) {
            val appear = ramp(s, 95.5f, 99.5f)
            val recedeIn = 1f - appear
            val scaleMul = .08f + .92f * appear
            val u = ramp(s, 99f, 110f)
            val ray = g.actor(RAY, 0, 48f * scaleMul, dt)
            ray.place(87f * (1f - u) + 65f * recedeIn, 44f - 57f * u + 32f * recedeIn, -93f - 125f * recedeIn)
            ray.yaw = 1.29f - 1.43f * u
            ray.pitch = -.37f + u * .69f
            ray.roll = .61f * sin(PI.toFloat() * u)
            for (i in 0..1) {
                val engine = g.actor(TURRET, i, 4.9f * scaleMul, dt, 31)
                engine.attach(ray, .563f * side(i), .09f, .095f)
            }
            val cover = g.actor(COVER, 0, 5.3f * scaleMul, dt, 46)
            cover.attach(ray, 0f, .17f, .072f)
            if (s >= 99f) {
                g.instruction = "右侧巨鳐正在蓄能"
                sweep(ray, 8, s - 104f, -1f, .51f)
            }
        }
    }

    private fun ray(): Boolean {
        val dead = fallenAt.isFinite()
        val after = s - fallenAt
        val dive = ramp(after, 0f, 9f)
        val vanish = if (dead) ramp(after, 4.5f, 14f) else 0f
        val rush = pulse(s, 24f, 30f, 34f, 40f) + pulse(s, 63f, 68f, 73f, 78f)
        val approach = 1f - ramp(s, 0f, 8f)
        val surge = pulse(s, 83f, 96f, 110f, 119f)
        val depth = 56f + 37f * approach - 12f * rush - 9f * surge + 5f * sin(s * .43f) + 120f * vanish
        if (dead) {
            g.instruction = if (after < 5f) "双翼熄灭 · 追上暗流" else "摆脱追兵 · 冲出深海"
            if (vanish < 1f) {
                val ray = g.actor(RAY, 0, 48f * (.06f + .94f * (1f - vanish)), dt)
                ray.place((5.1f + 8f * rush) * sin(.33f * s) - 38f * dive,
                    -4.4f - 8.6f * approach + 3.6f * sin(.49f * s) - 61f * dive - 75f * vanish, -depth)
                ray.yaw = -.14f * cos(.33f * s) - .62f * rush + .74f * dive
                ray.roll = .29f * sin(.36f * s) + 6.2831853f * ramp(s, 25f, 36f) -
                    6.2831853f * ramp(s, 64f, 75f) + 1.92f * dive
                ray.pitch = .26f + .08f * cos(.31f * s) + .18f * surge - 1.16f * dive - .02f * approach
                if (crossed(fallenAt + 1.4f) || crossed(fallenAt + 3.2f)) g.blast(ray, 22f)
            }
            kites(103f, 6, 1f, near = true)
            kites(112f, 6, -1f, near = true)
            return false
        }
        val ray = g.actor(RAY, 0, 48f, dt)
        ray.place((5.1f + 8f * rush) * sin(.33f * s) - 38f * dive,
            -4.4f - 8.6f * approach + 3.6f * sin(.49f * s) - 61f * dive, -depth)
        ray.yaw = -.14f * cos(.33f * s) - .62f * rush + .74f * dive
        ray.roll = .29f * sin(.36f * s) + 6.2831853f * ramp(s, 25f, 36f) -
            6.2831853f * ramp(s, 64f, 75f) + 1.92f * dive
        // Keep the dorsal engine above the tail in the pilot's sightline.
        ray.pitch = .26f + .08f * cos(.31f * s) + .18f * surge - 1.16f * dive - .02f * approach
        var wings = 0
        for (i in 0..1) {
            val engine = g.actor(TURRET, i, 4.9f, dt, 31)
            engine.attach(ray, .563f * side(i), .09f, .095f)
            wings += engine.hp
            if (s >= 5f && rush < .14f) g.target(engine)
            if (s >= 5f && crossed(6.4f + i * 10.2f)) g.fire(engine, true)
        }
        val armed = wings == 0 && s >= 40f
        val cover = g.actor(COVER, 0, 5.3f, dt, 46)
        cover.attach(ray, 0f, .17f, .072f)
        if (s < 5f) {
            g.instruction = "巨鳐逼近 · 追上它的双翼"
            return false
        }
        if (armed && rush < .14f) g.target(cover)
        val heart = if (cover.expired) {
            val core = g.actor(CORE, 0, 4.6f, dt, 76)
            core.attach(ray, 0f, .17f, .069f)
            if (s >= 78f) g.target(core)
            core
        } else cover
        g.bossActive = true
        g.bossHp = (wings + cover.hp + if (cover.expired) heart.hp else 76) / 184f
        if (heart.expired) {
            fallenAt = s
            g.blast(heart, 26f)
            return false
        }
        g.instruction = when {
            rush > .14f -> "巨鳐翻滚 · 迎击护卫"
            wings > 0 -> "击断巨鳐的两翼"
            !armed -> "追上巨鳐 · 扫清护卫"
            !cover.expired -> "击碎背甲"
            s < 78f -> "追踪流光 · 躲避尾刺"
            else -> text.countdown("击穿背部心核", ceil(121f - s).toInt())
        }
        // Each roll is preceded by a lateral discharge, then small escorts slip past.
        for (i in 0..7) {
            val at = when (i) {
                0 -> 11f
                1 -> 21f
                2 -> 46f
                3 -> 57f
                4 -> 80f
                5 -> 91f
                6 -> 102f
                else -> 113f
            }
            sweep(heart, 8 + i, s - at, side(i), .46f + i * .038f)
            if (i >= 2 && crossed(at + 5.8f)) g.fire(heart, i % 3 == 0)
        }
        kites(21f, 3, 1f, near = true)
        kites(27f, 6, -1f, near = true)
        kites(33f, 6, 1f, near = true)
        kites(55f, 3, -1f, near = true)
        kites(62f, 6, 1f, near = true)
        kites(69f, 6, -1f, near = true)
        kites(103f, 6, 1f, near = true)
        kites(112f, 6, -1f, near = true)
        return s >= 121f
    }

    private fun caldera() {
        g.instruction = when {
            s < 11f -> "沿地火上升 · 远离裂隙"
            s < 35f -> "拦截熔岩弹"
            s < 66f -> "扫过喷口 · 关闭火幕"
            s < 85f -> "急降 · 追上鲸犊"
            else -> "击穿封锁线"
        }
        mines(5f, 4, 0, true)
        kites(13f, 6, 1f)
        mines(21f, 6, 1, true)
        kites(28f, 6, -1f)
        // Four fissures open successively on opposite sides. Their plasma jets
        // expand across the central lane unless the vent has already been broken.
        for (i in 0..3) {
            val u = s - 35f - 8f * i
            if (u !in 0f..10f) continue
            val vent = g.actor(COVER, i + 2, 5.4f * pulse(u, -.02f, 1.4f, 8.2f, 10.1f), dt, 10)
            vent.at(.59f * side(i), -.64f + .53f * sin(u * .58f), 46f - u * 2.9f)
            vent.roll = .77f * u
            if (u in 1.3f..8.1f) g.target(vent)
            if (vent.fired == 0 && u > .84f) {
                vent.fired++
                g.fire(vent)
            }
            sweep(vent, 24 + i, u - 2.4f, -side(i), .68f, 2.5f)
        }
        kites(66f, 6, -1f)
        mines(74f, 6, 2, true)
        kites(82f, 6, 1f)
        mines(89f, 7, 3, true)
        kites(97f, 6, -1f)
        if (s >= 86.5f) {
            val appear = ramp(s, 86.5f, 91f)
            val recedeIn = 1f - appear
            val u = ramp(s, 90f, 110f)
            val calf = whale(
                1,
                13f * (.08f + .92f * appear),
                17f - 19f * u + 22f * recedeIn,
                -28f + 23.4f * u - 26f * recedeIn,
                74f - 56f * u + 78f * recedeIn,
                .73f - .94f * u
            )
            calf.pitch = .59f * (1f - u)
            calf.roll *= 1f - u
            if (crossed(96f)) g.onCue(GameCue.WHALE)
        }
    }

    /** Five suspended locks. Each fallen anchor removes a physical chain. After
     * the last anchor breaks, the centre falls open and only then takes damage. */
    private fun zenith(): Boolean {
        if (gates == 5) {
            g.instruction = "天锁尽解 · 穿云而上"
            // Fast pilots meet extra defenders. Let each squad finish peeling away
            // before the sun comes into view instead of clearing it at a fixed cut.
            if (nextGate <= 77f) kites(77f, 3, 1f)
            if (nextGate <= 84f) kites(84f, 6, -1f)
            if (nextGate <= 92f) kites(92f, 8, 1f)
            val u = ramp(s, 93f, 110f)
            if (u > .001f) {
                val sun = g.actor(ECLIPSE, 0, 53f * u, dt)
                sun.place(18f - 18f * u, 68f - 34f * u, -144f)
                sun.pitch = .42f * u
                sun.trail = (s - 110f) * .099f
                g.instruction = "日轮升起 · 留意赤色光束"
                if (nextGate <= 103f) sweep(sun, 24, s - 101f, 1f, .67f)
            }
            return false
        }
        if (s >= 104f) return true
        val age = s - nextGate
        if (age < 0f) {
            g.instruction = if (gates == 0) "攀上断塔 · 寻找天锁" else "天锁断开 · 继续攀升"
            return false
        }
        val n = 4 + gates
        val sign = side(gates)
        val emerge = ramp(age, 0f, 1.35f)
        val lockScale = .08f + .92f * emerge
        val ingress = 1f - ramp(age, 0f, 3.3f)
        val depth = 30f + 41f * ingress + 45f * (1f - emerge) + 2.1f * sin(s * .63f)
        val lock = g.actor(COVER, 9, 4.7f * lockScale, dt, 11 + 2 * gates, gates)
        lock.at(.11f * sin(s * .5f), .97f * ingress + .07f * sin(.71f * s), depth)
        lock.roll = .21f * sign * age
        var remaining = 0
        for (i in 0 until n) {
            val a = 6.2831853f * i / n + .34f * gates + sign * age * .13f
            val anchor = g.actor(ANCHOR, i, 2.6f * lockScale, dt, if (gates < 2) 2 else 3, gates)
            if (anchor.expired) continue
            remaining++
            anchor.at(lock.nx + .78f * cos(a), lock.ny + .69f * sin(a), depth - 1f)
            anchor.roll = a
            val line = g.actor(CHAIN, i, .22f, dt)
            line.fastenedTo = anchor
            line.place(lock.x, lock.y, lock.z)
            line.x2 = anchor.x
            line.y2 = anchor.y
            line.z2 = anchor.z
            if (age > 1.5f) g.target(anchor)
            if (i == n / 2 && age > 2.2f && anchor.fired == 0) {
                anchor.fired++
                g.fire(anchor, true)
            }
        }
        g.bossActive = true
        g.bossHp = (4f - gates + (remaining + lock.hp.toFloat() / lock.maxHp) / (n + 1)) / 5f
        g.instruction = if (remaining > 0) latches[gates] else cores[gates]
        if (remaining == 0) g.target(lock)
        val cycle = floor(age / 10f).toInt()
        sweep(lock, 16 + gates, age - 4.5f - 10f * cycle, sign * side(cycle), .48f + .053f * gates)
        if (lock.expired) {
            g.blast(lock, 12f)
            gates++
            nextGate = s + 2.8f
            if (gates == 5) g.onCue(GameCue.WHALE)
        }
        return false
    }

    /** Degrees of freedom for the sun are independent: the crown tilts, the wheel
     * accelerates then reverses, while the furnace tracks the pilot in depth. */
    private fun eclipse(): Boolean {
        val after = s - fallenAt
        val rupture = ramp(after, 0f, 12f)
        val entry = 1f - ramp(s, 0f, 10f)
        val press = pulse(s, 31f, 41f, 56f, 65f) + pulse(s, 96f, 107f, 132f, 144f)
        val wheel = .099f * s + .045f * max(0f, s - 24f) - .258f * max(0f, s - 65f) +
            .293f * max(0f, s - 100f) + 1.75f * rupture
        val sun = g.actor(ECLIPSE, 0, 53f * (1f - .99f * rupture), dt)
        val depth = 76f + 68f * entry - press * 24f + 5.5f * sin(s * .41f) + 62f * rupture
        sun.place((5f + 2f * press) * sin(s * .31f), 34f * entry + 2.8f * sin(s * .37f), -depth)
        sun.yaw = .21f * sin(.42f * s) + .53f * pulse(s, 35f, 39f, 42f, 47f) -
            .58f * pulse(s, 56f, 59f, 61f, 65f)
        sun.pitch = .11f * cos(.34f * s) + .31f * entry
        sun.roll = .17f * sin(.39f * s) + 1.27f * rupture
        sun.trail = wheel
        if (fallenAt.isFinite()) {
            g.instruction = "日冕坍缩 · 脱离火海"
            sun.flash = pulse(after, 0f, 1.6f, 5f, 11f)
            for (i in 1..6) {
                if (crossed(fallenAt + i * 1.24f)) g.blast(sun, 18f + 5f * i)
            }
            // Coronal arcs separate from the rotating shell, open out towards the
            // viewer, and dissolve as the great whale and the rescued calf return.
            for (i in 0..9) {
                val p = (after - .38f * i) / 9.2f
                if (p !in 0f..1f) continue
                val a = i * 2.4f + .62f * p
                val radius = 6f + 27f * p
                val streak = g.actor(WAKE, 8 + i, .42f + p * .5f, dt)
                streak.place(sun.x * (1f - p) + radius * cos(a),
                    sun.y * (1f - p) + radius * sin(a), -79f + 62f * p)
                streak.x2 = (radius - 6f) * cos(a - .18f)
                streak.y2 = (radius - 6f) * sin(a - .18f)
                streak.z2 = streak.z - 15f
                streak.trail = pulse(p, 0f, .16f, .67f, 1f)
            }
            val entryAt = min(139f, fallenAt + 3f)
            val spawnAt = max(fallenAt + .4f, entryAt - 2.6f)
            if (s >= spawnAt) {
                val appear = ramp(s, spawnAt, entryAt + 1.2f)
                val recedeIn = 1f - appear
                val scaleMul = .08f + .92f * appear
                val u = ramp(s, entryAt, 150f)
                val w = whale(
                    0,
                    GameKun.LENGTH * scaleMul,
                    247f - 154f * u + 120f * recedeIn,
                    -195f + 153f * u - 95f * recedeIn,
                    295f - 90f * u + 240f * recedeIn,
                    1.31f
                )
                w.pitch = .21f + .39f * sin(3.1415927f * u)
                w.roll *= 1f - u
                if (crossed(entryAt + 2f)) g.onCue(GameCue.WHALE)
                if (entryAt < 136f) {
                    val calf = whale(
                        1,
                        13f * scaleMul,
                        -17f + 21f * u - 73f * u * u * u - 22f * recedeIn,
                        -14f + 34f * u - 65f * u * u - 28f * recedeIn,
                        68f - 21f * u + 73f * u * u + 82f * recedeIn,
                        .89f * u
                    )
                    calf.pitch *= 1f - u
                    calf.roll *= 1f - u
                    if (u in .11f.. .72f && s < 142f) listen(calf, 6, 1.5f)
                }
            }
            return false
        }
        val shellHp = 49
        val heartHp = 80
        val armScale0 = .08f + .92f * ramp(s, 3.8f, 5.9f)
        if (s < 6f) {
            if (s >= 3.8f) {
                solarArms(sun, 0, 19, armScale0, false)
                val shell = g.actor(COVER, 0, sun.size * .107f * armScale0, dt, shellHp)
                shell.attach(sun, 0f, -.207f, .171f)
                shell.roll = wheel * -.54f
            }
            g.instruction = "逆光接近日轮"
            return false
        }
        val first = solarArms(sun, 0, 19)
        // The stationary mask carries the core below its eyes. Only the four
        // attachments on the outer wheel inherit its additional roll.
        val shell = g.actor(COVER, 0, sun.size * .107f, dt, shellHp)
        shell.attach(sun, 0f, -.207f, .171f)
        shell.roll = wheel * -.54f
        val exposed = s >= 40f && first == 0
        if (exposed) g.target(shell)
        val second = when {
            shell.expired && s >= 65f -> solarArms(sun, 1, 16)
            shell.expired && s >= 63.2f -> {
                solarArms(sun, 1, 16, .08f + .92f * ramp(s, 63.2f, 65f), false)
                64
            }
            else -> 64
        }
        val core = if (shell.expired) {
            val core = g.actor(CORE, 0, sun.size * .057f, dt, heartHp)
            core.attach(sun, 0f, -.207f, .171f)
            if (second == 0 && s >= 101f) g.target(core)
            core
        } else null
        g.bossActive = true
        g.bossHp = (first + shell.hp + second + (core?.hp ?: heartHp)).toFloat() /
            (76 + shellHp + 64 + heartHp)
        if (core?.expired == true) {
            fallenAt = s
            g.blast(core, 31f)
            return false
        }
        g.instruction = when {
            first > 0 -> "扫过日轮的四枚羽腕"
            !exposed -> "等待日轮倾斜 · 拦截护卫"
            !shell.expired -> "击碎炉壳"
            s < 65f -> "远离日冕 · 击落护卫"
            second > 0 -> "外轮反转 · 摧毁新生羽腕"
            s < 101f -> "拦截最后一队护卫"
            else -> text.countdown("焚尽日心", ceil(141f - s).toInt())
        }
        val emitter = core ?: shell
        for (i in 0..11) {
            val at = 10f + 10.8f * i
            val sign = side(i + i / 3)
            val wide = (i + 1) % 3 == 0
            sweep(emitter, 24, s - at, sign, if (wide) .84f else .48f, 2.6f, 1.62f)
            if (wide) sweep(emitter, 25, s - at - .64f, sign, .51f, 2.6f, 1.62f)
            if (crossed(at + 5.1f) || (i >= 9 && crossed(at + 6.2f))) g.fire(emitter, true)
        }
        kites(26f, 6, 1f, near = true)
        kites(33f, 6, -1f, near = true)
        kites(54f, 6, 1f, near = true)
        kites(60f, 3, -1f, near = true)
        kites(89f, 6, 1f, near = true)
        kites(95f, 6, -1f, near = true)
        return s >= 141f
    }

    private fun solarArms(sun: GameObject, generation: Int, hp: Int, scaleMul: Float = 1f, active: Boolean = true): Int {
        var remaining = 0
        for (i in 0..3) {
            val arm = g.actor(TURRET, 4 * generation + i, 4.95f * scaleMul, dt, hp, generation)
            if (arm.expired) continue
            val a = sun.trail + 1.5707964f * i
            arm.attach(sun, .782f * cos(a), .782f * sin(a), .117f)
            arm.roll = sun.roll + a
            if (active) g.target(arm)
            remaining += arm.hp
            val at = (if (generation == 0) 7f else 71f) + 10.8f * i
            if (active && i < 3 && crossed(at)) g.fire(arm)
        }
        return remaining
    }

    /** The calf's call follows a moving line of sight, rewarding continuous gaze
     * once per phrase. This uses the same two control axes as the combat route. */
    private fun listen(calf: GameObject, phrase: Int, duration: Float) {
        val wake = g.actor(WAKE, 3, .38f, dt)
        GameKun.call(wake, calf)
        wake.x2 = calf.x + 1.3f * sin(s)
        wake.y2 = calf.y + cos(s)
        wake.z2 = calf.z + 7f
        wake.trail = 1f
        g.listen(wake, 100 + phrase, dt, "凝望鲸犊 · 回应鲸歌", duration)
    }

    private fun home() {
        if (crossed(1.3f) || crossed(30f) || crossed(55f) || crossed(66f)) g.onCue(GameCue.WHALE)
        val approach = ramp(s, 0f, 18f)
        val turn = ramp(s, 11f, 30f)
        val rise = ramp(s, 32f, 51f)
        val far = ramp(s, 49f, 70f)
        // Reserve extra depth as the long flukes cross the centreline. Their live
        // bend is not included in the bind-pose clearance trace.
        val flukes = 52f * pulse(s, 10f, 16f, 24f, 31f) +
            73f * pulse(s, 29f, 36f, 43f, 52f) + 29f * pulse(s, 50f, 56f, 63f, 69f)
        // The juveniles are in front of the mother. Let her span the
        // horizon before she banks and climbs towards the last light.
        val guide = whale(0, GameKun.LENGTH, 93f - 172f * approach + 79f * turn,
            -42f + 66f * approach + 11f * sin(s * .29f) + 72f * far,
            205f - 56f * approach + 110f * turn + 95f * far + flukes,
            1.31f * (1f - turn) + .63f * turn + .109f * sin(.27f * s))
        guide.pitch = .21f * (1f - turn) + .47f * pulse(s, 33f, 44f, 50f, 62f)
        guide.roll = .17f * sin(.31f * s)
        val verse = ((s - 6f) / 8.5f).toInt().coerceIn(0, 4)
        val arc = GamePod.meridian(s)
        for (i in 0..7) {
            val voice = i == verse && s in 6f..48.5f
            val lift = if (voice) pulse(s - 8.5f * i, 6f, 8f, 12f, 14.5f) else 0f
            val w = g.actor(WHALE, i + 1, 13f + 1.7f * i, dt)
            GamePod.home(w, s, lift, rise, far, arc)
            if (voice) listen(w, i, 1.42f)
        }
        if (s >= 49f && s < 56f) g.instruction = "随鲸群飞向星海"
    }
}
