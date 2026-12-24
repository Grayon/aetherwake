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
        // Chapter 8 (08 北溟): original polar glacier blockade, high-altitude pod escort, and Sky-Gate.
        Wing(783f, 5, Formation.VEE), Wing(791.5f, 6, Formation.CROSS, 7.5f),
        Wing(801f, 5, Formation.HELIX, 7.5f), Wing(814f, 6, Formation.RISE, 7.5f),
        Wing(823f, 5, Formation.DIVE, 7.5f), Wing(834.5f, 6, Formation.LINE, 8f),
        Wing(852f, 6, Formation.CROSS, 7.5f),
        Wing(870.5f, 6, Formation.DIVE, 8f), Wing(879f, 7, Formation.HELIX, 7.6f),
        Wing(888.5f, 6, Formation.CROSS, 7.8f), Wing(897f, 5, Formation.VEE, 7.2f),
        Wing(918.5f, 4, Formation.VEE, 6.4f),
        Wing(938f, 5, Formation.CROSS, 7.2f), Wing(948f, 6, Formation.HELIX, 7.2f),
        Wing(956.5f, 5, Formation.RISE, 7f)
    )

    fun portrait() = flight.idle()

    fun fly(step: Float, previous: Float) {
        dt = step
        failed = false
        if (t < 925f) gateBrokenAt = Float.POSITIVE_INFINITY
        flight.fly(step)
        if (t >= GameChapter.MIRROR.start) {
            failed = secondAct.sample(step)
            return
        }
        ocean.sample(step, previous)
        when {
            g.harbourPass -> lookout()
            t in 36f..143f -> canyon(t - 36f)
            t in 780f..864.5f -> polarCorridor()
        }
        if (t in 96.8f..107.2f) fleet(99f, 6f, 4, 80f, -1)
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
            t in 780f..804.5f -> g.instruction = "闯入北溟哨线 · 击碎浮空雷链"
            t in 804.5f..843.5f -> g.instruction = "摧毁信标炮塔 · 阻断极光扫射"
            t in 869f..903f -> g.instruction = "护卫北迁鲸群 · 拦截高空追兵"
            t in 918f..924f -> g.instruction = "穿越极光云隙 · 接近北溟天闸"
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
            t in 356f..489.5f -> flagship()
            t in 489.5f..501.5f -> wreck()
            t in 784f..842f -> polarBlockade()
            t in 844f..865.5f -> twinCorvettes()
            t in 868.5f..902.5f -> polarPursuit()
            t in 924f..964.5f -> polarGate()
        }
    }

    private fun canyon(s: Float, envelope: Float = 1f, extraDepth: Float = 0f) {
        val density = pulse(s, 18f, 34f, 61f, 76f)
        val opening = pulse(s, 0f, 7f, 82f, 100f) * envelope
        for (i in 0..13) {
            val travel = (s * 12f + 8.9f * i) % 124f
            val depth = 119f - travel + extraDepth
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
        if (archTime in -9.5f..1.4f) {
            val archScale = envelope * ramp(archTime, -9.55f, -7.8f) * (1f - .85f * ramp(archTime, .4f, 1.4f))
            if (archScale > .02f) {
                val archDepth = 3.2f - archTime * 11.8f + extraDepth
                val arch = g.actor(ARCH, 0, 18f * archScale, dt)
                arch.place(-.3f + g.curveOffset(archDepth), -.55f, -archDepth)
                arch.roll = .09f
            }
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

    private fun fleet(at: Float, duration: Float, count: Int, range: Float, side: Int) {
        val elapsed = t - at
        val env = ramp(t, at - 2.2f, at + .2f) * (1f - ramp(t, at + duration - .2f, at + duration + 2.2f))
        val recede = 1f - env
        val distMul = 1f + 1.35f * recede
        val scaleMul = .08f + .92f * env
        for (i in 0 until count) {
            val ship = g.actor(SHIP, i + 3, (14f + 2.6f * i) * scaleMul, dt)
            val bx = side * (range * (.21f * i - .25f) - elapsed * 2.5f)
            val by = range * (.08f + .087f * sin(i * 4.17f)) + 2f * cos(t * .6f + i)
            val bz = -range - 8f * i
            ship.place(bx * distMul, by * distMul, bz * distMul)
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
            val droneEnv = ramp(p, -.01f, .09f) * (1f - .90f * ramp(p, .86f, 1f))
            val o = g.actor(DRONE, squadron * 8 + i, span * droneEnv.coerceAtLeast(.02f), dt, 1, index)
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
        val emerge = ramp(p, 0f, .098f)
        val recedeIn = 1f - emerge
        val sink = ramp(p, .90f, 1f)
        val hullScale = (.08f + .92f * emerge) * (.10f + .90f * (1f - sink))
        val arrive = 1f - ramp(p, 0f, .22f)
        val turn = ramp(p, .49f, .76f)
        val fall = ramp(p, .83f, 1f)
        val hull = g.actor(SHIP, 0, (if (captive) 34f else 29f) * hullScale, dt, stamp = at.toInt())
        hull.yaw = side * (1.37f - 2.55f * turn + .22f * sin(t * .61f))
        hull.pitch = .09f * sin(t * .72f) - .48f * fall
        hull.roll = .09f * cos(.85f * t) + fall * .57f
        hull.place(
            side * (23f * arrive + 2.7f * sin(t * .51f) + 42f * recedeIn),
            2.2f * sin(t * .64f) + arrive * 11f - 23f * fall + 18f * recedeIn - 28f * sink,
            -29f - arrive * 38f - turn * 3f + 1.8f * cos(t * .5f) - 95f * recedeIn - 55f * sink
        )
        if (p < .1f) return
        var destroyed = 0
        val toward = hull.z * sin(hull.yaw) - hull.x * cos(hull.yaw)
        val flank = if (toward < 0f) -1f else 1f
        val facing = abs(toward) > hull.size * .19f
        val mountScale = (.10f + .90f * ramp(p, .1f, .14f)) * (.10f + .90f * (1f - sink))
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 1.92f * mountScale, dt, 2, at.toInt())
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
            val latch = g.actor(ANCHOR, 6, 2.9f * mountScale, dt, 6, at.toInt())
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

    /** 356–489.5 s. Emerge out of the storm wall, traverse batteries and break the furnace. */
    private fun flagship() {
        val emerge = ramp(t, 356f, 361.5f)
        val recedeIn = 1f - emerge
        val ship = g.actor(SHIP, 1, 79f * (.08f + .92f * emerge), dt)
        val approach = 1f - ramp(t, 358f, 369f)
        val turn = ramp(t, 396f, 421f)
        val under = pulse(t, 401f, 409f, 413f, 421f)
        val straight = pulse(t, 395f, 403f, 413f, 424f)
        val boiler = ramp(t, 423f, 437f)
        val broken = ramp(t, 478f, 489.5f)
        ship.yaw = 4.64f - 3.07f * turn + .16f * sin(t * .34f)
        ship.roll = .12f * cos(.46f * t) + .18f * under
        ship.pitch = .092f * sin(.49f * t)
        val elapsed = max(0f, t - 358f)
        ship.place(
            (1f - boiler) * (15f * sin(.18f * elapsed) + 32f * approach) +
                boiler * (1f - broken) * (6.4f * sin(.48f * t) - 3.7f) + 65f * recedeIn,
            .93f + 2.4f * sin(.47f * t) + under * 16f + broken * 7f + 18f * recedeIn,
            -44f - 54f * approach - straight * 18f + boiler * 3f + 4f * cos(.34f * t) - 165f * recedeIn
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
        val gunScale = .12f + .88f * ramp(t, from, from + .45f)
        var destroyed = 0
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 3.1f * gunScale, dt, 4, from.toInt())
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
        val sink = ramp(t, 496.5f, 501.5f)
        val scaleMul = .08f + .92f * (1f - sink)
        for (i in 0..1) {
            val sign = if (i == 0) -1f else 1f
            val half = g.actor(if (i == 0) BOW else STERN, 0, 79f * scaleMul, dt)
            half.place(
                sign * (6.3f * u + .57f * u * u),
                8f + 3.7f * u - .96f * u * u - 45f * sink,
                -39f - 2f * u - 65f * sink
            )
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

    private var gateBrokenAt = Float.POSITIVE_INFINITY

    /** Stage 8A: High-latitude polar glacier spires & beacon watchtowers flanking a wide lane. */
    private fun polarCorridor() {
        val s = t - 780f
        val env = (.32f + .68f * ramp(t, 780f, 785.5f)) * (1f - ramp(t, 859.5f, 864.5f))
        for (i in 0..9) {
            val travel = (s * 12.5f + i * 13.2f) % 132f
            val depth = 126f - travel
            val side = if (i % 2 == 0) -1f else 1f
            val scale = env * ramp(travel, 0f, 14f) * (1f - ramp(travel, 118f, 132f))
            if (scale <= .02f) continue
            val beacon = i == 1 || i == 5
            val kind = if (beacon) ISLAND else ICE
            val radius = (if (beacon) 6.2f else 8.4f + (i % 3) * 2.4f) * scale
            val spire = g.actor(kind, i, 2f * radius, dt)
            val aisle = 21f + radius * 1.45f + max(0f, depth) * .32f
            val y = if (beacon) -4f + 5f * sin(i * 2.1f)
                else -8f + 9f * sin(i * 2.3f) + 12f * g.dive
            spire.place(side * aisle + g.curveOffset(depth), y, -depth)
            spire.yaw = i * 2.19f
            spire.roll = .09f * sin(i * 1.4f)
            spire.pitch = if (!beacon && i % 3 == 0) 3.14159f else .06f * cos(i * 1.7f)
        }
    }

    /** Stage 8A: Suspended aerial tether-mine gates & telegraphed polar plasma watchtowers. */
    private fun polarBlockade() {
        val gates = floatArrayOf(784.5f, 797f, 811f, 825.5f)
        for (w in gates.indices) {
            val start = gates[w]
            val age = t - start
            if (age !in 0f..8.6f) continue
            val bank = 16 + (w % 2) * 4
            val stamp = start.toInt()
            var prevMine: GameObject? = null
            for (i in 0..3) {
                val p = (age - (i / 2) * .28f) / 8.2f
                if (p !in 0f..1f) continue
                val pair = i / 2
                val side = if (i % 2 == 0) -1f else 1f
                val mineEnv = ramp(p, -.01f, .14f) * (1f - .90f * ramp(p, .85f, 1f))
                val mine = g.actor(ANCHOR, bank + i, 2.85f * mineEnv.coerceAtLeast(.03f), dt, 2, stamp)
                if (mine.expired) {
                    if (i % 2 == 0) prevMine = null
                    continue
                }
                val depth = 52f - 37f * ramp(p, 0f, .86f) - pair * 2.5f
                val nx = side * (.48f - .10f * p) + .04f * sin(t + i)
                val ny = (if (pair == 0) .42f else -.32f) + .08f * cos(t * .9f + w + i)
                mine.place(nx * Game.SLOPE_X * depth + g.curveOffset(depth) * .25f, ny * Game.SLOPE_Y * depth, -depth)
                mine.roll = age * .75f * side
                if (p in .15f.. .82f) g.target(mine)
                if (mine.fired == 0 && p > .42f && i % 2 == w % 2) {
                    mine.fired++
                    g.fire(mine, pair == 0)
                }
                if (i % 2 == 0) {
                    prevMine = mine
                } else if (prevMine != null && p < .78f) {
                    val cable = g.actor(CHAIN, bank + pair, .24f, dt)
                    cable.fastenedTo = prevMine
                    cable.place(prevMine.x, prevMine.y, prevMine.z)
                    cable.x2 = mine.x
                    cable.y2 = mine.y
                    cable.z2 = mine.z
                    prevMine = null
                }
            }
        }
        for (k in 0..2) {
            val start = 805.5f + k * 12f
            val age = t - start
            if (age !in 0f..9.6f) continue
            val side = if (k % 2 == 0) -1f else 1f
            val scale = 3.4f * pulse(age, -.02f, 1.2f, 8f, 9.6f)
            val emitter = g.actor(TURRET, 20 + k, scale.coerceAtLeast(.04f), dt, 4, start.toInt())
            if (emitter.expired) continue
            val depth = 50f - 2.8f * age
            emitter.place(
                side * .54f * Game.SLOPE_X * depth,
                (.32f + .11f * cos(age)) * Game.SLOPE_Y * depth,
                -depth
            )
            if (age in 1f..7.8f) g.target(emitter)
            polarSweep(emitter, 4 + k, age - 1.35f, -side, .46f, 2.5f, 1.5f)
        }
    }

    private fun polarSweep(
        source: GameObject, slot: Int, age: Float, safe: Float,
        width: Float, windup: Float, duration: Float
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
        if (line.trail > .18f && abs(g.dragon.x - line.x2) < .23f + .5f * line.size &&
            abs(g.dragon.y - line.y2) < .58f + .5f * line.size && line.fired == 0) {
            line.fired++
            g.hurt()
        }
    }

    /** Stage 8A Climax: Twin polar corvettes pincer from port and starboard simultaneously. */
    private fun twinCorvettes() {
        val p = (t - 844f) / 21.5f
        val emerge = ramp(p, 0f, .13f)
        val recedeIn = 1f - emerge
        val sink = ramp(p, .86f, 1f)
        val hullScale = (.08f + .92f * emerge) * (.08f + .92f * (1f - sink))
        val mountScale = (.10f + .90f * ramp(p, .11f, .17f)) * (.10f + .90f * (1f - sink))
        var destroyed = 0
        val totalGuns = 6
        for (k in 0..1) {
            val side = if (k == 0) -1f else 1f
            val slot = if (k == 0) 0 else 2
            val hull = g.actor(SHIP, slot, 28f * hullScale, dt, stamp = 844)
            hull.yaw = side * (1.42f - .28f * p) + .08f * sin(t * .51f + k)
            hull.pitch = .07f * sin(t * .63f + k) - .42f * sink
            hull.roll = -side * .12f + .07f * cos(t * .71f + k) + side * .48f * sink
            hull.place(
                side * (18.5f + 3.5f * p + 34f * recedeIn) + 1.6f * sin(t * .49f + k),
                (if (k == 0) 3.4f else -2.1f) + 2f * cos(t * .57f + k) + 15f * recedeIn - 32f * sink,
                -(if (k == 0) 38f else 42f) - 88f * recedeIn - 55f * sink + 1.8f * sin(t * .43f + k)
            )
            if (p < .11f) continue
            val toward = hull.z * sin(hull.yaw) - hull.x * cos(hull.yaw)
            val flank = if (toward < 0f) -1f else 1f
            var hullBroken = 0
            for (i in 0..2) {
                val gun = g.actor(TURRET, k * 3 + i, 2.05f * mountScale, dt, 2, 844)
                val z = i * .48f - .48f
                gun.attach(hull, flank * rail(z), if (i == 1) -.014f else gallery(z), z)
                if (gun.expired) {
                    destroyed++
                    hullBroken++
                } else if (p < .83f) {
                    g.target(gun)
                }
                if (p >= .20f + .16f * i + .08f * k && gun.fired == 0 && !gun.expired) {
                    gun.fired++
                    g.fire(gun, i != 1)
                }
            }
            if (p >= .84f && hull.fired == 0) {
                hull.fired++
                if (hullBroken < 2) g.hurt()
                g.blast(hull, 12f)
            }
        }
        if (p in .11f.. .82f) {
            g.instruction = if (destroyed < totalGuns) {
                text.progress("迎击双舷猎舰 · 摧毁舷炮", destroyed, totalGuns)
            } else "双舰失能 · 突入极光航道"
        }
    }

    /** Stage 8B: High-altitude pursuit cutters firing down while the free Kun pod glides below. */
    private fun polarPursuit() {
        val appear = ramp(t, 868.5f, 872.2f)
        val vanish = ramp(t, 898.8f, 902.5f)
        val env = appear * (1f - vanish)
        val recede = 1f - env
        val shipScale = .08f + .92f * env
        val p = (t - 868.5f) / 34f
        for (k in 0..1) {
            val side = if (k == 0) -1f else 1f
            val ship = g.actor(SHIP, 3 + k, 24f * shipScale, dt, stamp = 869)
            ship.yaw = -side * 1.38f + .11f * sin(t * .37f + k)
            ship.pitch = -.08f + .05f * cos(t * .43f + k) + .22f * vanish
            ship.roll = side * (.14f + .32f * vanish)
            ship.place(
                side * (33f + 34f * recede) + 3.5f * sin(t * .34f + k),
                (if (k == 0) 28.5f else 31.5f) + 36f * recede + 2.2f * cos(t * .41f + k),
                -(if (k == 0) 126f else 134f) - 145f * recede + 3.6f * sin(t * .29f + k)
            )
            if (env < .85f) continue
            val toward = ship.z * sin(ship.yaw) - ship.x * cos(ship.yaw)
            val flank = if (toward < 0f) -1f else 1f
            for (i in 0..1) {
                val gun = g.actor(TURRET, 6 + k * 2 + i, 2.3f * shipScale, dt, 2, 869)
                val z = if (i == 0) -.28f else .24f
                gun.attach(ship, flank * .185f, -.055f, z)
                if (!gun.expired && t < 897.5f) g.target(gun)
                if (!gun.expired && gun.fired == 0 && p >= .16f + .18f * (k * 2 + i)) {
                    gun.fired++
                    g.fire(gun, true)
                }
            }
        }
    }

    /** Stage 8C: Revolving Polar Sky-Gate Boss (北溟天闸) guarding the plunge into Mirror Sea. */
    private fun polarGate() {
        val defeated = gateBrokenAt.isFinite()
        val after = if (defeated) t - gateBrokenAt else 0f
        val collapse = if (defeated) ramp(after, .5f, 4.3f) else 0f
        val emerge = ramp(t, 924f, 926.8f)
        val recedeIn = 1f - emerge
        val endSink = ramp(t, 960.5f, 964.5f)
        val sink = max(collapse, endSink)
        if (defeated && collapse >= 1f) {
            g.instruction = "北溟天闸洞开 · 准备迎归鲸群"
            return
        }
        val gateScale = (.08f + .92f * emerge) * (.08f + .92f * (1f - sink))

        val command = g.actor(SHIP, 1, 46f * gateScale, dt, stamp = 924)
        command.yaw = 1.57f + .09f * cos(t * .31f)
        command.pitch = .05f * sin(t * .37f) - .38f * sink
        command.roll = .12f * sin(t * .41f) + .55f * sink
        command.place(
            4.5f * sin(t * .33f),
            23f + 18f * recedeIn - 34f * sink,
            -94f - 110f * recedeIn - 65f * sink
        )

        val hubX = 5.6f * cos((t - 924f) * .32f)
        val hubY = 6.2f + .7f * sin(t * .48f) + 12f * recedeIn - 24f * sink
        val hubZ = -43f - 75f * recedeIn - 48f * sink
        val plateHp = 14
        val coreHp = 20
        val plate = g.actor(COVER, 0, 5.8f * gateScale, dt, plateHp, 924)
        plate.place(hubX, hubY, hubZ)
        plate.roll = -(t - 924f) * .45f

        if (defeated) {
            g.instruction = "北溟天闸洞开 · 准备迎归鲸群"
            if (command.fired == 0 && after >= .35f) {
                command.fired = 1
                g.blast(command, 22f)
            }
            return
        }

        val rx = 11f * (.35f + .65f * emerge)
        val ry = 3.8f * (.35f + .65f * emerge)
        var livePylons = 0
        var pylonHp = 0
        for (i in 0..3) {
            val pylon = g.actor(ANCHOR, i, 3f * gateScale, dt, 3, 924)
            if (pylon.expired) continue
            livePylons++
            pylonHp += pylon.hp
            val a = (t - 924f) * .58f + i * 1.5707964f
            pylon.place(hubX + rx * cos(a), hubY + ry * sin(a), hubZ + 1.2f)
            pylon.roll = a
            val spoke = g.actor(CHAIN, i, .26f, dt)
            spoke.fastenedTo = pylon
            spoke.place(hubX, hubY, hubZ)
            spoke.x2 = pylon.x
            spoke.y2 = pylon.y
            spoke.z2 = pylon.z
            if (t >= 926.8f) {
                g.target(pylon)
                val salvo = floor((t - 927.8f - i * 2.1f) / 8.8f).toInt()
                if (salvo >= 0 && salvo >= pylon.fired) {
                    pylon.fired++
                    g.fire(pylon, true)
                }
            }
        }

        if (t < 926.8f) {
            g.instruction = "极光风暴汇聚 · 北溟天闸升起"
            return
        }

        val focus = if (!plate.expired) plate else {
            val core = g.actor(CORE, 0, 4.8f * gateScale, dt, coreHp, 924)
            core.place(hubX, hubY, hubZ)
            core.roll = (t - 924f) * .72f
            core
        }
        val maxTotal = 12f + plateHp + coreHp
        val curTotal = pylonHp + (if (plate.expired) focus.hp else plate.hp + coreHp)
        g.bossActive = true
        g.bossHp = curTotal / maxTotal

        if (focus.expired) {
            gateBrokenAt = t
            g.bossActive = false
            g.blast(focus, 24f)
            g.blast(command, 20f)
            g.instruction = "北溟天闸洞开 · 准备迎归鲸群"
            return
        }

        val deadline = 949f
        if (livePylons > 0) {
            g.instruction = text.progress("击碎四枚旋锁 · 解开天闸护盾", 4 - livePylons, 4)
        } else {
            g.target(focus)
            val left = ceil(deadline - t).toInt().coerceAtLeast(0)
            g.instruction = text.countdown(if (!plate.expired) "击碎北溟闸盖" else "击穿天闸核心", left)
        }
        if (t >= deadline) failed = true

        for (k in 0..2) {
            val at = 929.5f + k * 8.5f
            polarSweep(focus, 8 + k, t - at, if (k % 2 == 0) 1f else -1f, .52f, 2.5f, 1.5f)
        }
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
