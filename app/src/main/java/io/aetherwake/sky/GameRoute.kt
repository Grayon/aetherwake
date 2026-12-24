package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * The route is cued in film seconds, including the cuts between close passes. The duration
 * of the encounter stays musical while enemies, locks, damage and the result remain live.
 */
internal class GameRoute(private val g: Game) {
    private val ocean = GameOcean(g)
    private val text = ObjectiveText()
    private val secondAct = GameSecondAct(g, text)
    private val flight = GameFlight(g)
    private val t get() = g.time
    private var dt = 0f
    var failed = false
        private set

    private enum class Formation { VEE, CROSS, HELIX, DIVE, RISE, LINE }
    private class Wing(val at: Float, val count: Int, val form: Formation, val duration: Float = 9f)
    private val starboard = Wing(362f, 6, Formation.CROSS, 7f)
    private val port = Wing(417f, 6, Formation.CROSS, 7f)
    private val wings = arrayOf(
        Wing(50f, 4, Formation.VEE), Wing(56f, 6, Formation.LINE),
        Wing(63f, 7, Formation.CROSS), Wing(73f, 4, Formation.DIVE),
        Wing(79f, 6, Formation.RISE), Wing(87f, 5, Formation.CROSS),
        Wing(105f, 7, Formation.HELIX), Wing(113f, 5, Formation.DIVE),
        Wing(121f, 8, Formation.LINE), Wing(128f, 6, Formation.VEE),
        Wing(143f, 5, Formation.CROSS), Wing(151f, 4, Formation.RISE, 7f),
        Wing(165f, 4, Formation.DIVE, 7f),
        Wing(176f, 5, Formation.RISE), Wing(183f, 5, Formation.CROSS),
        Wing(190f, 8, Formation.HELIX), Wing(198f, 5, Formation.LINE),
        Wing(207f, 7, Formation.DIVE), Wing(214f, 8, Formation.VEE),
        Wing(233f, 5, Formation.RISE), Wing(241f, 6, Formation.CROSS), Wing(249f, 6, Formation.HELIX),
        Wing(256f, 4, Formation.RISE, 6.4f),
        Wing(289f, 4, Formation.DIVE), Wing(297f, 6, Formation.CROSS),
        Wing(304f, 4, Formation.LINE, 7f),
        Wing(315f, 6, Formation.VEE), Wing(322f, 7, Formation.RISE),
        Wing(341f, 4, Formation.DIVE), Wing(350f, 5, Formation.CROSS, 7f),
        Wing(371f, 4, Formation.CROSS),
        Wing(389f, 5, Formation.HELIX), Wing(405f, 6, Formation.RISE),
        Wing(422f, 4, Formation.LINE), Wing(445f, 4, Formation.DIVE),
        Wing(464f, 6, Formation.CROSS), Wing(475f, 8, Formation.HELIX),
        Wing(495f, 7, Formation.DIVE), Wing(503f, 4, Formation.VEE),
        Wing(514f, 8, Formation.RISE), Wing(521f, 5, Formation.CROSS),
        // The last 217 s of the first act reinterpret the montage as a playable reprise.
        Wing(783f, 6, Formation.LINE), Wing(791f, 4, Formation.CROSS, 6f),
        Wing(798.4f, 5, Formation.DIVE), Wing(805f, 6, Formation.HELIX, 7.5f),
        Wing(813.5f, 4, Formation.VEE, 6.2f), Wing(826f, 6, Formation.RISE, 7f),
        Wing(834.4f, 5, Formation.VEE),
        Wing(840f, 8, Formation.LINE), Wing(859f, 6, Formation.CROSS),
        Wing(870f, 7, Formation.RISE), Wing(878f, 8, Formation.HELIX, 7.2f),
        Wing(889f, 8, Formation.VEE), Wing(894f, 6, Formation.CROSS),
        Wing(900.5f, 4, Formation.HELIX, 6.4f),
        Wing(942f, 6, Formation.DIVE), Wing(949f, 7, Formation.LINE)
    )

    fun portrait() = flight.idle()

    fun fly(step: Float, previous: Float) {
        dt = step
        failed = false
        flight.fly(step)
        if (t >= GameChapter.MIRROR.start) {
            failed = secondAct.sample(step)
            return
        }
        ocean.sample(step, previous)
        when {
            g.harbourPass -> lookout()
            t in 36f..143f -> {
                canyon(t - 36f)
                if (t in 99f..105f) fleet(99f, 4, 80f, -1)
            }
            t in 780f..809f -> {
                canyon(t - 737f)
                if (t in 797f..804f) fleet(797f, 3, 93f, -1)
            }
            t in 812f..830f -> fleet(812f, 4, 107f, 1)
            t in 830f..849f -> canyon(t - 773f)
            t in 949f..<965f -> canyon(t - 925f)
        }
        when {
            t in 45f..<51.5f -> g.instruction = "眼追或转头瞄准 · 等待敌机出现标记"
            t in 51.5f..66f -> g.instruction = when {
                g.assisted -> "眼追或转头扫过标记 · 自动齐射"
                g.lockCount == Game.MAX_LOCKS -> "锁定已满 · 松开发射导弹"
                g.locked -> "保持捏住继续扫锁 · 松开发射导弹"
                g.bestChain > 0 -> "捏住或按住一次可连扫八锁 · 松开齐射"
                else -> "单手捏住不放眼追扫锁 · 或按住扳机/拖动"
            }
            t in 68f..76f -> g.instruction = "扫过标记 · 拦截来弹"
            t in 94f..98.1f -> g.instruction = "抬头寻找峡谷尽头的鲸影"
            t in 152f..160f -> g.instruction = "跟随俯冲的翼群潜入风暴"
            t in 166f..175f -> g.instruction = "沿锁链追踪捕鲸舰队"
            t in 183f..194f -> g.instruction = "拦截俯冲的护卫群"
            t in 209f..217f -> g.instruction = "护住云鲸的背鳍"
            t in 313f..323f -> g.instruction = "循鲸背追赶牵引舰"
            t in 404f..416f -> g.instruction = "从舰腹穿行至另一舷"
            t in 495f..503f -> g.instruction = "拦截残余护卫"
            t in 513f..523f -> g.instruction = "为云鲸打开上升航道"
            t in 530f..533f -> g.instruction = "跟随云鲸冲出风暴"
            t in 780f..790f -> g.instruction = if (g.assisted) "扫过敌机 · 自动齐射" else "捏住眼追或按住扳机扫过敌机 · 松开齐射"
            t in 817f..825f -> g.instruction = "俯冲翻滚 · 追踪舰队"
            t in 872f..886f -> g.instruction = "保护云鲸"
        }
        for (i in wings.indices) {
            val wing = wings[i]
            val age = t - wing.at
            if (age in 0f..wing.duration) formation(wing, i, age)
        }
        when {
            t in 134f..160f -> cruiser(134f, 26f, 4, false)
            t in 222f..260f -> cruiser(222f, 38f, 5, true)
            t in 279f..311f -> cruiser(279f, 32f, 5, true)
            t in 326f..353f -> cruiser(326f, 27f, 7, true)
            t in 358f..489.5f -> flagship()
            t in 489.5f..499f -> wreck()
            t in 848f..869f -> cruiser(848f, 21f, 7, true)
            t in 925f..946f -> finale()
            t in 955f..<965f -> cruiser(955f, 10f, 3, false)
        }
    }

    private fun canyon(s: Float) {
        val density = pulse(s, 18f, 34f, 61f, 76f)
        val opening = pulse(s, 0f, 7f, 82f, 100f)
        for (i in 0..13) {
            val travel = (s * 12f + 8.9f * i) % 124f
            val depth = 119f - travel
            val side = if (i % 2 == 0) -1f else 1f
            val radius = (3.6f + (i % 4) * 1.71f + density * 2.85f)
            val scale = opening * ramp(travel, 0f, 8f) * (1f - ramp(travel, 114f, 124f))
            if (scale <= .02f) continue
            val rock = g.actor(ISLAND, i, 2f * radius * scale, dt)
            val aisle = 7.1f + radius + (1f - density) * 5.2f + depth * .24f
            rock.place(side * aisle + g.curveOffset(depth), -3.6f + 7.6f * sin(i * 3.56f), -depth)
            rock.yaw = i * 2.67f
            rock.roll = .08f * sin(i * 1.38f)
        }
        val archTime = s - 61f
        if (archTime in -9f..1f) {
            val archDepth = 3.2f - archTime * 11.8f
            val arch = g.actor(ARCH, 0, 18f * ramp(archTime, -9.1f, -8f), dt)
            arch.place(-.3f + g.curveOffset(archDepth), -.55f, -archDepth)
            arch.roll = .09f
        }
    }

    private fun lookout() {
        // Four cutters cross the sky above the brow. Keep them well above
        // the ridge of the back and out of the path of the long near fin.
        val u = (t - 14f) * .1f
        for (i in 0..3) {
            val ship = g.actor(SHIP, i + 3, 14f + 2.6f * i, dt)
            val range = 135f + 14.2f * i
            val high = if (i % 2 == 0) .31f else .175f
            val lift = high + (.51f - high) * ramp(t, 15.86f, 20.86f)
            ship.place(range * (-.37f + .268f*i - u*.59f),
                range*(lift + .059f*cos(1.36f*i+t*.42f)), -range)
            ship.yaw = 1.24f + .091f * sin(t*.6f+i)
            ship.pitch = .07f * cos(i+.23f*t)
            ship.roll = .09f * sin(i+u*4.3f)
        }
    }

    private fun fleet(at: Float, count: Int, range: Float, side: Int) {
        val elapsed = t - at
        for (i in 0 until count) {
            val ship = g.actor(SHIP, i + 3, 14f + 2.6f * i, dt)
            ship.place(side * (range * (.21f * i - .25f) - elapsed * 2.5f),
                range * (.08f + .087f * sin(i * 4.17f)) + 2f * cos(t * .6f + i),
                -range - 8f * i)
            ship.yaw = side * 1.18f
            ship.pitch = .06f * cos(i + .23f * t)
        }
    }

    private fun formation(wing: Wing, index: Int, age: Float) {
        for (i in 0 until wing.count) {
            val p = (age - .074f * i) / (wing.duration - .074f * i)
            if (p !in 0f..1f) continue
            val lane = i * 2f / (wing.count - 1) - 1f
            val side = if (i % 2 == 0) -1f else 1f
            val a = lane * 3.14f + p * 3.3f
            val spread = .83f * lane
            val nx: Float
            val ny: Float
            when (wing.form) {
                Formation.VEE -> {
                    nx = spread + .1f * sin(t)
                    ny = -.29f + abs(lane) * .84f + .17f * sin(t * .73f)
                }
                Formation.CROSS -> {
                    nx = side * (1.3f - 2.65f * p) + lane * .19f
                    ny = .68f * lane + .16f * sin(6f * p)
                }
                Formation.HELIX -> {
                    val angle = i * (6.2831853f / wing.count) + p * 2.83f
                    nx = .8f * cos(angle)
                    ny = .73f * sin(angle)
                }
                Formation.DIVE -> {
                    nx = spread * .9f + .14f * cos(a)
                    ny = 1.16f - 2.2f * p + .27f * sin(a * 1.4f)
                }
                Formation.RISE -> {
                    nx = spread - .11f * sin(a)
                    ny = -.98f + 1.61f * p + .27f * cos(a)
                }
                Formation.LINE -> {
                    nx = spread + .09f * sin(t)
                    ny = .31f + .38f * cos(a)
                }
            }
            val pass = ramp(p, .72f, 1f)
            // Ship escorts peel off the near rail. A 60 m spawn here would put a lock
            // marker on a target that is hidden behind the hull or inside the great whale.
            val near = wing.at in 128f..530f || wing.at in 848f..899f || wing.at >= 942f
            val distance = when (wing.at) {
                87f -> 27f
                151f, 256f, 304f, 341f, 350f -> 14f
                297f, 859f -> 11.6f
                else -> if (near) 17f else 33f
            }
            val depth = 11f + (distance - 11f) * (1f - ramp(p, if (near) 0f else -.06f, .69f)) +
                1.25f * sin(a + i) - pass * 6f
            val squadron = if (index >= 70) 3 else index % 3
            val span = if (near) 1.3f else 2.35f
            val o = g.actor(DRONE, squadron * 8 + i, span * ramp(p, -.01f, .09f), dt, 1, index)
            o.place(nx * depth * Game.SLOPE_X + pass * side * 6f,
                ny * depth * Game.SLOPE_Y + pass * (2f + side * 3f), -depth)
            o.roll = .31f * sin(t * 2.3f + i) + .63f * side * pass
            o.pitch = -.24f * sin(a)
            o.yaw = 3.14f - nx * .42f - pass * side * .76f
            o.trail = ramp(p, .42f, .73f)
            val ready = if (near) .09f else .18f
            if (p in ready.. .83f) g.target(o)
            val lead = i == wing.count / 2
            val escort = !near && i == 0
            // Drones become targetable before firing so enemy formations present markers
            // ahead of incoming ordnance instead of triggering lone pre-lock intercept shots.
            if (o.fired == 0 && (lead && p > (if (near) .28f else .21f) || escort && p > .195f)) {
                o.fired++
                g.fire(o, lead && index % 3 == 0)
            }
        }
    }

    /** Small airships pivot through a broadside pass, then present a stern winch. */
    private fun cruiser(at: Float, duration: Float, count: Int, captive: Boolean) {
        val p = (t - at) / duration
        val side = if (at == 279f || at == 326f) -1f else 1f
        val arrive = 1f - ramp(p, 0f, .22f)
        val turn = ramp(p, .49f, .76f)
        val fall = ramp(p, .83f, 1f)
        val hull = g.actor(SHIP, 0, if (captive) 34f else 29f, dt, stamp = at.toInt())
        hull.yaw = side * (1.37f - 2.55f * turn + .22f * sin(t * .61f))
        hull.pitch = .09f * sin(t * .72f) - .48f * fall
        hull.roll = .09f * cos(.85f * t) + fall * .57f
        hull.place(side * (23f * arrive + 2.7f * sin(t * .51f)),
            2.2f * sin(t * .64f) + arrive * 11f - 23f * fall,
            -29f - arrive * 38f - turn * 3f + 1.8f * cos(t * .5f))
        if (p < .1f) return
        var destroyed = 0
        val toward = hull.z * sin(hull.yaw) - hull.x * cos(hull.yaw)
        val flank = if (toward < 0f) -1f else 1f
        val facing = abs(toward) > hull.size * .19f
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 1.92f, dt, 2, at.toInt())
            val z = i * 1.08f / (count - 1) - .54f
            // Keep the fore gun's bore clear of the next gallery during a turn.
            val railX = if (i == 0) .160f else rail(z)
            gun.attach(hull, flank * railX, if (i % 2 == 0) gallery(z) else -.014f, z)
            if (gun.expired) destroyed++ else if (p < .84f && facing) g.target(gun)
            if (facing && p >= .2f + .47f * i / count && i % 2 == 0 && gun.fired == 0) {
                gun.fired++
                g.fire(gun, true)
            }
        }
        if (captive) {
            val latch = g.actor(ANCHOR, 6, 2.9f, dt, 6, at.toInt())
            latch.attach(hull, flank * .154f, -.087f, .5f)
            if (!latch.expired && p < .89f) {
                if (facing && (destroyed == count || p > .55f)) g.target(latch)
                val line = g.actor(CHAIN, 6, .34f, dt)
                line.fastenedTo = latch
                line.place(latch.x, latch.y, latch.z)
                ocean.winch(line, side)
                if (latch.targetable) g.instruction = "摧毁绞盘 · 切断锁链"
            }
        }
        if (destroyed < count && p < .78f && g.instruction.isEmpty()) {
            g.instruction = text.progress("摧毁舰炮", destroyed, count)
        }
        if (p >= .83f && hull.fired == 0) {
            hull.fired++
            if (destroyed < count / 2) g.hurt()
            g.blast(hull, 13f)
        }
    }

    // Half-beam at the working gallery. The stem narrows before the harpoon
    // battery and the furnace grating stands proud of the midship plating.
    private fun rail(z: Float) = when {
        z < -.52f -> .139f
        z < -.32f -> .158f
        abs(z - .164f) < .09f -> .2f
        else -> .177f
    }

    private fun gallery(z: Float) = if (abs(z) > .483f) .083f else .114f

    /** 358–430 s. Traverse the starboard battery, dive below the bow and climb up the port side. */
    private fun flagship() {
        val ship = g.actor(SHIP, 1, 79f, dt)
        val approach = 1f - ramp(t, 358f, 369f)
        val turn = ramp(t, 396f, 421f)
        val under = pulse(t, 401f, 409f, 413f, 421f)
        val straight = pulse(t, 395f, 403f, 413f, 424f)
        val boiler = ramp(t, 423f, 437f)
        val broken = ramp(t, 478f, 489.5f)
        ship.yaw = 4.64f - 3.07f * turn + .16f * sin(t * .34f)
        ship.roll = .12f * cos(.46f * t) + .18f * under
        ship.pitch = .092f * sin(.49f * t)
        ship.place(
            (1f - boiler) * (15f * sin(.18f * (t - 358f)) + 32f * approach) +
                boiler * (1f - broken) * (6.4f * sin(.48f * t) - 3.7f),
            .93f + 2.4f * sin(.47f * t) + under * 16f + broken * 7f,
            -44f - 54f * approach - straight * 18f + boiler * 3f + 4f * cos(.34f * t)
        )
        if (t < 362f) return
        when {
            t < 405f -> battery(ship, starboard, 405f, 1f, 10)
            t < 417f -> Unit
            t < 437f -> battery(ship, port, 437f, -1f, 7)
            else -> furnace(ship, 437f, 480f, 51, 64)
        }
    }

    private fun battery(hull: GameObject, wing: Wing, to: Float, side: Float, count: Int) {
        val from = wing.at
        val p = (t - from) / (to - from)
        var destroyed = 0
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 3.1f, dt, 4, from.toInt())
            val z = i * 1.27f / (count - 1) - .635f
            gun.attach(hull, side * rail(z), if (i % 2 == 0) gallery(z) else -.016f, z)
            if (gun.expired) destroyed++
            if (p >= .11f + .78f * i / count && i % 2 == 0 && gun.fired == 0) {
                gun.fired++
                g.fire(gun, i % 4 == 0)
            }
            if (abs(sin(hull.yaw)) > .54f) g.target(gun)
        }
        if (destroyed == count) {
            g.instruction = "火力压制完成"
            if (p < .76f) {
                // If the pilot stripped the broadside early, its hangar sends interceptors.
                val wave = floor((t - from) / 7f).toInt()
                val age = t - from - wave * 7f
                formation(wing, 70 + wave, age)
            }
        } else {
            g.instruction = text.progress(if (side > 0f) "右舷炮台" else "左舷炮台", destroyed, count)
        }
    }

    /** Armour and the pressure vessel share a mount. Sweeping over the same target can
     * bank multiple bolts, while interceptable mortar shells flank the sightline. */
    private fun furnace(ship: GameObject, from: Float, deadline: Float, plateHp: Int, coreHp: Int) {
        val plate = g.actor(COVER, 0, ship.size * .083f, dt, plateHp, from.toInt())
        plate.attach(ship, -.198f, .015f, .164f)
        val focus = if (!plate.expired) plate else {
            val core = g.actor(CORE, 0, ship.size * .068f, dt, coreHp, from.toInt())
            core.place(plate.x, plate.y, plate.z)
            core
        }
        g.bossActive = true
        g.bossHp = (if (plate.expired) focus.hp else plate.hp + coreHp).toFloat() / (plateHp + coreHp)
        if (!focus.expired) {
            g.target(focus)
            val left = ceil(deadline - t).toInt().coerceAtLeast(0)
            g.instruction = text.countdown(if (!plate.expired) "击破炉盖" else "摧毁熔炉核心", left)
            if (t >= deadline) failed = true
        } else {
            g.instruction = "熔炉失压 · 脱离舰身"
        }
        for (i in 0..3) {
            val vent = g.actor(TURRET, i + 12, 2.6f, dt, 3, from.toInt())
            vent.attach(ship, -.179f, .115f, (i - 1.5f) * .244f)
            if (!focus.expired) {
                val salvo = floor((t - from - i * 2.42f) / 9.68f).toInt()
                if (salvo >= vent.fired) {
                    vent.fired++
                    g.fire(vent, true)
                }
            } else {
                g.target(vent)
                if (t - from > .73f * (deadline - from) && vent.fired < 100) {
                    vent.fired = 100
                    g.blast(vent, 7f)
                }
            }
        }
    }

    private fun wreck() {
        val u = t - 489.5f
        for (i in 0..1) {
            val sign = if (i == 0) -1f else 1f
            val half = g.actor(if (i == 0) BOW else STERN, 0, 79f, dt)
            half.place(sign * (6.3f * u + .57f * u * u), 8f + 3.7f * u - .96f * u * u, -39f - 2f * u)
            half.yaw = 1.57f + sign * .095f * u
            half.pitch = sign * .15f * u
            half.roll = sign * .38f * u
            if (half.fired == 0) {
                g.blast(half, 24f)
                half.fired++
                g.cueAt(GameCue.BREAK, half)
            }
            if (half.fired < 5 && u > half.fired * .78f) {
                g.blast(half, 10f)
                half.fired++
            }
        }
    }

    private fun finale() {
        val ship = g.actor(SHIP, 1, 58f, dt, stamp = 925)
        val u = ramp(t, 925f, 930f)
        val fall = ramp(t, 943f, 946f)
        ship.place(26f * (1f - u) + 4f * sin(.65f * t) - 4.7f * u,
            .5f + 1.9f * cos(t) - 20f * fall, -35f - 29f * (1f - u))
        ship.yaw = 1.48f + .13f * cos(.66f * t)
        ship.roll = .21f * sin(.52f * t) + fall
        if (t >= 928f) furnace(ship, 928f, 943f, 13, 17)
    }
}

/** One entry per route. Only the displayed integers and caption affect the text. */
internal class ObjectiveText {
    private var caption = ""
    private var value = 0
    private var total = -1
    private var text = ""

    fun countdown(label: String, seconds: Int) = format(label, seconds, 0)
    fun progress(label: String, done: Int, count: Int) = format(label, done, count)

    private fun format(label: String, number: Int, count: Int): String {
        if (caption != label || value != number || total != count) {
            text = if (count == 0) "$label · ${number}s" else "$label · $number / $count"
            caption = label
            value = number
            total = count
        }
        return text
    }
}
