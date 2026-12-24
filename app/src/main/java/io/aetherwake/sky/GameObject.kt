package io.aetherwake.sky

import kotlin.math.*

enum class GamePhase {
    TITLE, DAWN, RESCUE, BOSS, ESCORT, MEMORY, ICEBOUND, ABYSSAL, VOLCANIC, CELESTIAL, WON, LOST
}

/** Narrative chapters and restart points measured from take-off, in seconds. */
enum class GameChapter(val start: Float, val title: String, val phase: GamePhase) {
    NIGHT(0f, "夜航", GamePhase.DAWN),
    PASS(45f, "云隘", GamePhase.DAWN),
    ABYSS(162f, "深渊", GamePhase.RESCUE),
    ARMADA(295f, "铁幕", GamePhase.BOSS),
    FURNACE(400f, "熔心", GamePhase.BOSS),
    SONG(530f, "鲸歌", GamePhase.ESCORT),
    MIGRATION(620f, "归墟", GamePhase.ESCORT),
    MEMORY(780f, "北溟", GamePhase.MEMORY),
    MIRROR(997f, "镜海", GamePhase.ICEBOUND),
    FROST(1095f, "冰庭", GamePhase.ICEBOUND),
    TIDE(1200f, "潮门", GamePhase.ABYSSAL),
    CITY(1310f, "沉城", GamePhase.ABYSSAL),
    CURRENT(1420f, "逆流", GamePhase.ABYSSAL),
    CALDERA(1550f, "赤渊", GamePhase.VOLCANIC),
    ASH(1660f, "烬雨", GamePhase.VOLCANIC),
    ZENITH(1770f, "天枢", GamePhase.CELESTIAL),
    ECLIPSE(1880f, "蚀日", GamePhase.CELESTIAL),
    HOME(2030f, "星归", GamePhase.CELESTIAL)
}

enum class GameKind {
    DRAGON, WHALE, ISLAND, ARCH, SHIP, BOW, STERN, DRONE, ANCHOR, TURRET, COVER, CORE, WOUND,
    BOLT, MISSILE, FIREBALL, BURST, CHAIN, DEBRIS, WAKE,
    ICE, RUIN, JELLY, RAY, ECLIPSE, CINDER, BEAM
}

enum class GameCue { SHOT, HIT, BREAK, SNAP, LOCK, VOLLEY, HURT, WHALE, ANSWER, WIN, LOSE }

/**
 * One visible subject, with a stable id for its lifetime. Render synchronously after Game.step.
 * Metres, Y up, -Z forward, intrinsic YXZ angles in radians. Size is diameter, wingspan, or
 * bow-to-stern length. Chains, beams and trails span (x,y,z) to (x2,y2,z2).
 * For BEAM, flash is warning charge and trail is active intensity. For ECLIPSE,
 * trail is the relative roll of the independent wheel in radians.
 */
class GameObject internal constructor(
    val id: Int,
    val kind: GameKind,
    var size: Float,
    val maxHp: Int = 0,
    val slot: Int = 0
) {
    var x = 0f
    var y = 0f
    var z = 0f
    var yaw = 0f
    var pitch = 0f
    var roll = 0f
    var x2 = 0f
    var y2 = 0f
    var z2 = 0f

    var hp = maxHp
    var flash = 0f
    var trail = 0f
    var targetable = false
    var escortThreat = false
        internal set
    var focused = false
    var lockCount = 0
    val locked get() = lockCount != 0
    /** True while locked for a salvo or while launched homing bolts are still en route. */
    val engaged get() = lockCount != 0 || enRoute != 0
    var age = 0f
        internal set

    internal val nx get() = x / max(.01f, -z * Game.SLOPE_X)
    internal val ny get() = y / max(.01f, -z * Game.SLOPE_Y)
    internal var stamp = 0
    internal var frame = -1
    internal var fired = 0
    internal var enRoute = 0
    internal var progress = 0f
    internal var remaining = Float.POSITIVE_INFINITY
    internal var counted = false
    internal var expired = false
    // Remove dependent geometry even when the hit arrives after route sampling.
    internal var fastenedTo: GameObject? = null

    internal fun place(x: Float, y: Float, z: Float) {
        this.x = x
        this.y = y
        this.z = z
        if (kind == GameKind.TURRET) {
            // The gun travels with its parent but the trunnion can swivel.
            // Keep the optical axis (+Z) on the pilot, including a rolled wheel.
            yaw = atan2(-x, -z)
            pitch = atan2(y, hypot(x, z))
        }
    }

    /** Transform an attachment from the two-metre model into the player's flight space. */
    internal fun attach(parent: GameObject, u: Float, v: Float, w: Float) {
        val r = parent.size * .5f
        val cr = cos(parent.roll)
        val sr = sin(parent.roll)
        val cp = cos(parent.pitch)
        val sp = sin(parent.pitch)
        val cy = cos(parent.yaw)
        val sy = sin(parent.yaw)
        val a = u * cr - v * sr
        val b = u * sr + v * cr
        val h = b * cp - w * sp
        val c = b * sp + w * cp
        place(
            parent.x + r * (a * cy + c * sy),
            parent.y + r * h,
            parent.z + r * (c * cy - a * sy)
        )
    }
}

/** Model-space distances to the visible emitting faces. Attach the
 * projectile, beam and hot centre to the same spot after rotation. */
internal inline fun GameObject.atEmitter(use: (Float, Float, Float) -> Unit) {
    if (kind == GameKind.JELLY) {
        val f = 1f - min(.18f, .54f * size / max(.01f, -z))
        use(x * f, y * f, z * f)
        return
    }
    val face = when (kind) {
        GameKind.TURRET -> .517f
        GameKind.COVER -> .480f
        GameKind.CORE -> .486f
        GameKind.ANCHOR -> .471f
        else -> 0f
    } * size
    val h = cos(pitch) * face
    use(x + sin(yaw) * h, y - sin(pitch) * face, z + cos(yaw) * h)
}

internal const val MISSILE_NOZZLE = .483f

internal fun ease(fraction: Float): Float {
    val u = fraction.coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

internal fun ramp(t: Float, begin: Float, end: Float) = ease((t - begin) / (end - begin))

internal fun pulse(t: Float, a: Float, b: Float, c: Float, d: Float) =
    ramp(t, a, b) * (1f - ramp(t, c, d))
