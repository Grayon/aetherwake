package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/** Sweep to reserve individual bolts, release to launch a staggered salvo. */
internal class GameCombat(private val g: Game) {
    val locks = ArrayList<GameObject>(Game.MAX_LOCKS)
    private val effects = ArrayList<Flight>(48)
    var focused = false
        private set
    var demoX = 0f
        private set
    var demoY = 0f
        private set
    private var held = false
    private var chargeTime = 0f
    private var sinceLock = 0f
    private var reload = 0f
    private var lastFocus = -1
    private var pilotTarget: GameObject? = null

    // Bolts home on the locked target. Escort torpedoes track the calf until intercepted.
    private class Flight(
        val obj: GameObject, val duration: Float, val target: GameObject?,
        val fromX: Float, val fromY: Float, val fromZ: Float,
        var toX: Float, var toY: Float, var toZ: Float,
        val bend: Float, val lift: Float,
        var landed: Boolean = false, var hold: Float = 0f
    )

    fun reset() {
        for (lock in locks) lock.lockCount--
        locks.clear()
        effects.clear()
        focused = false
        held = false
        pilotTarget = null
        demoX = 0f
        demoY = 0f
        chargeTime = 0f
        sinceLock = 0f
        reload = 0f
        lastFocus = -1
    }

    fun advance(dt: Float, firing: Boolean, auto: Boolean, eyeAssisted: Boolean = false) {
        val initial = effects.size
        for (i in 0 until initial) update(effects[i], dt)
        // Step newly spawned bursts & debris on the exact impact frame so the ignition flash
        // and flying shards appear simultaneously with the piercing bolt and break SFX.
        val sparkDt = min(dt, .016f)
        for (i in initial until effects.size) update(effects[i], sparkDt)
        effects.removeAll { it.obj.expired }
        locks.removeAll {
            if (!g.cinematic && !g.listening && g.present(it)) false
            else {
                it.lockCount--
                true
            }
        }
        if (g.cinematic || g.listening) {
            held = false
            focused = false
            chargeTime = 0f
            sinceLock = .16f
            reload = min(reload, 0f)
            lastFocus = -1
            return
        }
        val acquired = findFocus(eyeAssisted)
        focused = acquired != null
        acquired?.focused = true
        reload -= dt
        sinceLock += dt
        if (locks.isEmpty()) chargeTime = 0f else chargeTime += dt

        if (held && !firing && !auto) {
            release()
        } else if (firing || auto) {
            if (held && !firing && locks.isNotEmpty()) {
                release()
            } else {
                val candidate = if (auto) {
                    val threat = findImminentThreat()
                    if (threat != null && (acquired == null || (acquired.kind != MISSILE && acquired.kind != FIREBALL))) threat
                    else acquired ?: threat
                } else acquired
                if (reload <= 0f && candidate != null && locks.size < Game.MAX_LOCKS &&
                    candidate.lockCount + candidate.enRoute < candidate.hp &&
                    (sinceLock >= .16f || lastFocus != candidate.id)
                ) {
                    locks.add(candidate)
                    candidate.lockCount++
                    sinceLock = 0f
                    lastFocus = candidate.id
                    g.onCue(GameCue.LOCK)
                } else if (firing && !held && acquired == null && locks.isEmpty() && reload <= 0f) {
                    // A tap off a marker fires immediately. Intersect the actual sightline in flight.
                    bolt(null, 0)
                    g.onCue(GameCue.SHOT)
                }
                if (auto && locks.isNotEmpty()) {
                    val emergency = locks.any {
                        (it.kind == MISSILE || it.kind == FIREBALL) && it.remaining <= .52f
                    }
                    val promptThreat = locks.any {
                        ((it.kind == MISSILE || it.kind == FIREBALL) &&
                            (it.remaining <= .72f || it.z > -24f || it.escortThreat)) || it.z > -9f
                    }
                    val urgent = (emergency && (chargeTime >= .04f || locks.any {
                        (it.kind == MISSILE || it.kind == FIREBALL) && it.remaining <= .32f
                    })) || (promptThreat && chargeTime >= .125f)
                    val maxCharge = if (firing) 1.15f else 1.8f
                    if (locks.size == Game.MAX_LOCKS || urgent || chargeTime >= maxCharge || sinceLock >= .43f) {
                        release()
                    }
                }
            }
        } else if (locks.isNotEmpty()) release()
        held = firing
    }

    private fun findImminentThreat(): GameObject? {
        var best: GameObject? = null
        var bestScore = Float.POSITIVE_INFINITY
        for (obj in g.objects) {
            if ((obj.kind != MISSILE && obj.kind != FIREBALL) || !obj.targetable || obj.expired) continue
            if (obj.hp <= obj.lockCount + obj.enRoute) continue
            if (obj.remaining <= .85f || obj.progress >= .58f || obj.z > -22f) {
                val score = if (obj.escortThreat) obj.remaining * .75f else obj.remaining
                if (score < bestScore) {
                    bestScore = score
                    best = obj
                }
            }
        }
        return best
    }

    private fun findFocus(eyeAssisted: Boolean = false): GameObject? {
        var best = 1f
        var focus: GameObject? = null
        val baseCone = if (eyeAssisted) .175f else .14f
        for (obj in g.objects) {
            if (!obj.targetable || obj.expired || obj.hp <= obj.lockCount + obj.enRoute) continue
            val dx = obj.x + g.aimX * obj.z * Game.SLOPE_X
            val dy = obj.y + g.aimY * obj.z * Game.SLOPE_Y
            val ordnance = obj.kind == FIREBALL || obj.kind == MISSILE
            val closeBoost = if (ordnance) ramp(obj.progress, .62f, .88f) else 0f
            // Fast incoming ordnance gets extra pointing tolerance as it approaches; eye tracking
            // gets wider angular magnetism to absorb natural ~1-1.5 deg gaze calibration variance.
            val tolerance = when {
                eyeAssisted && ordnance -> .102f + .023f * closeBoost
                eyeAssisted -> .072f
                ordnance -> .075f + .022f * closeBoost
                else -> .047f
            }
            val maxCone = if (ordnance) .21f else baseCone
            val radius = min(maxCone * -obj.z, obj.size * .5f - obj.z * tolerance)
            var miss = (dx * dx + dy * dy) / (radius * radius)
            if (eyeAssisted && obj.id == lastFocus) miss *= .80f
            if (miss < best) {
                best = miss
                focus = obj
            }
        }
        return focus
    }

    private fun release() {
        if (locks.isEmpty()) return
        for (i in locks.indices) {
            val target = locks[i]
            target.lockCount--
            bolt(target, i)
        }
        g.chain(locks.size)
        g.onCue(if (locks.size > 1) GameCue.VOLLEY else GameCue.SHOT)
        reload = .15f
        chargeTime = 0f
        locks.clear()
    }

    private fun bolt(target: GameObject?, slot: Int) {
        val dragon = g.dragon
        val ray = g.effect(BOLT, .53f, 0, slot)
        val intercept = target != null && (target.kind == MISSILE || target.kind == FIREBALL)
        ray.age = if (intercept) -.018f * min(slot, 3) else -.036f * slot
        target?.let { it.enRoute++ }
        val depth = target?.let { -it.z } ?: 63f
        val sign = if (slot % 2 == 0) 1 else -1
        val duration = when {
            intercept -> (.08f + depth / 175f).coerceAtMost(.28f)
            target != null -> (.16f + depth / 95f).coerceAtMost(.75f)
            else -> (.13f + depth / 111f).coerceAtMost(.72f)
        }
        effects.add(Flight(
            ray, duration, target,
            dragon.x, dragon.y + .13f, dragon.z - .25f,
            target?.x ?: g.aimX * depth * Game.SLOPE_X,
            target?.y ?: g.aimY * depth * Game.SLOPE_Y, -depth,
            if (target != null) sign * (.84f + slot * .26f) else 0f,
            if (target != null) .43f + (slot % 4) * .62f else 0f
        ))
    }

    fun fire(source: GameObject, missile: Boolean, calf: GameObject? = null) {
        if (source.expired || source.z > -7f) return
        val projectile = g.effect(if (missile) MISSILE else FIREBALL, if (missile) 1.38f else .56f, 1, 0)
        projectile.escortThreat = calf != null
        val duration = when {
            calf != null -> 4.4f
            missile -> 2.9f
            else -> 2.15f
        }
        projectile.progress = 0f
        projectile.remaining = duration
        source.atEmitter { mx, my, mz ->
            effects.add(Flight(
                projectile, duration, calf, mx, my, mz,
                g.dragon.x, g.dragon.y, g.dragon.z,
                if (missile) 1.7f * cos(g.time * 2f) else .28f,
                if (calf != null) 4f else if (missile) 2.6f else .36f
            ))
        }
    }

    fun burst(source: GameObject, diameter: Float) {
        val large = diameter >= 9f
        val flare = g.effect(BURST, diameter, 0, source.slot)
        effects.add(Flight(flare, if (large) 1.25f else .58f, null,
            source.x, source.y, source.z, source.x, source.y, source.z, diameter, 0f))
        if (source.kind == FIREBALL || source.kind == MISSILE) return
        val count = (if (large) 7 else 3).coerceAtMost(46 - effects.size)
        for (i in 0 until count) {
            val angle = source.id * .61f + 2.4f * i
            val d = diameter * (.57f + i * .08f)
            val chunk = g.effect(DEBRIS, d * .14f, 0, i)
            // Sample the torn hull just once. A piece of plating starts on
            // the exposed flank, then continues independently of either half.
            if (source.kind == BOW || source.kind == STERN) {
                chunk.attach(source, -.152f, .015f, if (source.kind == BOW) -.04f else .04f)
            } else chunk.place(source.x, source.y, source.z)
            effects.add(Flight(chunk, 1.02f + .1f * i, null,
                chunk.x, chunk.y, chunk.z, chunk.x + cos(angle) * d,
                chunk.y + sin(angle) * d - 3.4f, min(-4.2f, chunk.z + d * .48f), 0f, 1.6f))
        }
    }

    private fun update(path: Flight, dt: Float) {
        val obj = path.obj
        if (obj.expired) return
        if (path.landed) {
            path.hold -= dt
            if (path.hold <= 0f) {
                obj.expired = true
                return
            }
            obj.place(path.toX, path.toY, path.toZ)
            g.show(obj)
            return
        }
        obj.age += dt
        if (obj.age < 0f) return
        val t = (obj.age / path.duration).coerceAtMost(1f)
        obj.progress = t
        obj.remaining = max(0f, (1f - t) * path.duration)
        val target = path.target
        if (target != null) {
            if (!g.present(target)) {
                obj.expired = true
                if (obj.kind == BOLT) target.enRoute--
                return
            }
            path.toX = target.x
            path.toY = target.y
            path.toZ = if (obj.escortThreat) target.z + target.size * .1f else target.z
        } else if (obj.kind == FIREBALL || obj.kind == MISSILE) {
            // Pure automatic rail flight: incoming ordnance homes onto the mount so players
            // must intercept fireballs and missiles instead of coasting out of the way on curves.
            path.toX = g.dragon.x
            path.toY = g.dragon.y
            path.toZ = g.dragon.z
        }
        val homing = obj.kind == BOLT && target != null
        // Cubic homing arc peaks at 1.0 (t = 1/3) for dramatic fan-out, then turns smoothly
        // nose-in (curve -> 0, d(curve)/dt -> 0) so missiles pierce straight into target center.
        val curve = if (homing) 6.75f * t * (1f - t) * (1f - t) else 4f * t * (1f - t)
        val dx = path.toX - path.fromX
        val dy = path.toY - path.fromY
        val dz = path.toZ - path.fromZ
        obj.place(path.fromX + dx * t + path.bend * curve, path.fromY + dy * t + path.lift * curve, path.fromZ + dz * t)
        when (obj.kind) {
            BURST -> {
                obj.place(path.fromX, path.fromY, path.fromZ)
                obj.size = path.bend * sqrt(max(.001f, t))
                obj.flash = 1f - t
            }
            DEBRIS -> {
                // Different release angles prevent every plate from turning
                // edge-on in unison. Keep the spin deterministic on replay.
                val sign = if (obj.id % 2 == 0) 1f else -1f
                val tumble = if (obj.id % 3 == 0) -1f else 1f
                obj.roll = (obj.id % 71) * 1.31f + tumble * (7.5f + .51f * (obj.id % 7)) * t
                obj.pitch = ((obj.id % 17 * 3 % 17) - 8) * .26f + sign * (6.1f + .5f * (obj.id % 9)) * t
                obj.size *= exp(-dt * 1.4f)
                obj.flash = max(0f, 1f - 2.7f * t)
            }
            else -> {
                val dCurve = if (homing) 6.75f * (1f - t) * (1f - 3f * t) else (4f - 8f * t)
                val vx = dx + path.bend * dCurve
                val vy = dy + path.lift * dCurve
                obj.yaw = atan2(-vx, -dz)
                obj.pitch = atan2(vy, sqrt(vx * vx + dz * dz))
                val tail = (t - .17f).coerceAtLeast(0f)
                val arc = if (homing) 6.75f * tail * (1f - tail) * (1f - tail) else 4f * tail * (1f - tail)
                obj.x2 = path.fromX + dx * tail + path.bend * arc
                obj.y2 = path.fromY + dy * tail + path.lift * arc
                obj.z2 = path.fromZ + dz * tail
                obj.trail = min(1f, t * 9f)
                if (obj.kind == BOLT) {
                    if (target == null) {
                        for (other in g.objects) {
                            if (!other.targetable || other.expired) continue
                            val radius = .25f + other.size * .55f
                            if (abs(obj.z - other.z) < radius + abs(dz) * dt / path.duration &&
                                hypot(obj.x - other.x, obj.y - other.y) < radius) {
                                g.hit(other)
                                obj.expired = true
                                return
                            }
                        }
                    } else if (t == 1f) {
                        target.enRoute--
                        g.hit(target)
                    }
                } else if (obj.escortThreat && target != null) {
                    obj.targetable = t < .97f && abs(obj.nx) <= 1.72f && abs(obj.ny) <= 1.72f
                    if (t == 1f) {
                        g.hurtCalf(target)
                        burst(obj, 3f)
                    }
                } else {
                    obj.targetable = t < .95f && obj.z < -1.8f && abs(obj.nx) <= 1.72f && abs(obj.ny) <= 1.72f
                    // Body and saddle take damage. The tips of the wings can graze a shot.
                    val radius = if (obj.kind == MISSILE) .43f else .36f
                    if (hypot(path.toX - g.dragon.x, path.toY - g.dragon.y) < radius) {
                        g.danger = max(g.danger, t)
                        if (t == 1f) g.hurt()
                    }
                }
            }
        }
        if (t == 1f) {
            if (homing) {
                // Hold the piercing bolt at exact target center for 20 ms so both 30 Hz sub-steps
                // and 60-90 Hz frames draw the ribbon all the way into the exploding ship before fading.
                path.landed = true
                path.hold = .020f
                g.show(obj)
            } else obj.expired = true
        } else g.show(obj)
    }

    /**
     * A spectator sees the exact same authored automatic flight rail as a live player;
     * pilot() only automates the targeting reticle (demoX/Y) for locks and whale songs.
     */
    fun pilot(dt: Float) {
        val previous = pilotTarget
        val threat = g.objects.firstOrNull {
            it.escortThreat && it.targetable && it.hp > it.lockCount + it.enRoute
        } ?: g.objects.firstOrNull {
            (it.kind == FIREBALL || it.kind == MISSILE) && it.targetable &&
                it.hp > it.lockCount + it.enRoute && it.age > .45f
        }
        val active = previous != null && g.present(previous) && previous.targetable &&
            previous.hp > previous.lockCount + previous.enRoute
        if (threat != null) pilotTarget = threat else if (!active) {
            var priority = Float.POSITIVE_INFINITY
            pilotTarget = null
            for (obj in g.objects) {
                if (!obj.targetable || obj.expired || obj.hp <= obj.lockCount + obj.enRoute) continue
                val cost = hypot(obj.nx - demoX, obj.ny - demoY) + when (obj.kind) {
                    CORE, COVER -> -3f
                    FIREBALL, MISSILE -> -1.8f
                    TURRET, ANCHOR -> -1f
                    else -> 0f
                }
                if (cost < priority) {
                    priority = cost
                    pilotTarget = obj
                }
            }
        }
        val closest = pilotTarget ?: g.objects.firstOrNull { it.kind == WAKE && it.slot == 3 }
        val ax: Float
        val ay: Float
        when {
            g.beamWarning -> {
                ax = g.evadeSide * .65f
                ay = .10f
            }
            closest != null -> {
                ax = closest.nx
                ay = closest.ny
            }
            else -> {
                ax = .18f * sin(g.time * .42f)
                ay = .08f * cos(g.time * .55f)
            }
        }
        val aimBlend = 1f - exp(-7.2f * dt)
        demoX += (ax.coerceIn(-1.65f, 1.65f) - demoX) * aimBlend
        demoY += (ay.coerceIn(-1.65f, 1.65f) - demoY) * aimBlend
    }
}
