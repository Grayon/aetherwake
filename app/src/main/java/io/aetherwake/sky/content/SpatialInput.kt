package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal object TrackingPermissions {
    const val EYE = "com.picovr.permission.EYE_TRACKING"
    const val HAND = "com.picovr.permission.HAND_TRACKING"
    val ALL = arrayOf(EYE, HAND)
}

internal const val MAX_AIM = 1.65f

/**
 * Intersect a 3D ray (origin P, direction D) in the calibrated flight frame (-Z forward)
 * with the target/reticle projection plane at z = -SweepAim.MARK_DEPTH and normalize to
 * Game aim coordinates in [-MAX_AIM, MAX_AIM]. Returns false when the ray points away from the plane.
 */
internal fun projectRayToAim(
    originX: Float, originY: Float, originZ: Float,
    dirX: Float, dirY: Float, dirZ: Float,
    out: FloatArray
): Boolean {
    if (!originX.isFinite() || !originY.isFinite() || !originZ.isFinite() ||
        !dirX.isFinite() || !dirY.isFinite() || !dirZ.isFinite()
    ) return false
    if (dirZ >= -0.15f) return false
    val planeZ = -SweepAim.MARK_DEPTH
    val dzToPlane = planeZ - originZ
    if (dzToPlane >= -0.2f) return false
    val t = dzToPlane / dirZ
    if (!t.isFinite() || t <= 0.1f) return false
    val hitX = originX + t * dirX
    val hitY = originY + t * dirY
    out[0] = (hitX / (SweepAim.MARK_DEPTH * Game.SLOPE_X)).coerceIn(-MAX_AIM, MAX_AIM)
    out[1] = (hitY / (SweepAim.MARK_DEPTH * Game.SLOPE_Y)).coerceIn(-MAX_AIM, MAX_AIM)
    return true
}

/**
 * Saccade-aware adaptive eye-gaze filter with blink-droop rejection and staleness fallback.
 *
 * - During fixation (low angular speed), damps physiological micro-jitter (~4.2 Hz cutoff)
 *   so small targets stay steadily focused.
 * - During saccades (fast eye jump to a new target), opens cutoff up to 32 Hz for sub-frame snap.
 * - During brief natural eye blinks (missing frame or sudden downward eyelid droop), holds the
 *   last clean aim for up to 220 ms so blinking never drops locks or pulls the sight downward.
 */
internal class EyeAimFilter {
    companion object {
        private const val MIN_CUTOFF_HZ = 3.8f
        private const val MAX_CUTOFF_HZ = 30f
        private const val DEAD_SPEED = 3.5f
        private const val SPEED_GAIN = 2.8f
        private const val BLINK_HOLD_S = 0.22f
        private const val STALE_TIMEOUT_S = 0.35f
        private const val BLINK_DROP_Y = -0.78f
        private const val BLINK_JUMP_Y = 0.45f
    }

    private var hasSample = false
    private var lastTimestamp = 0L
    private var staleTime = 0f
    private var blinkHold = 0f

    var active = false
        private set
    var x = 0f
        private set
    var y = 0f
        private set

    fun reset() {
        hasSample = false
        lastTimestamp = 0L
        staleTime = 0f
        blinkHold = 0f
        active = false
        x = 0f
        y = 0f
    }

    fun update(dt: Float, rawX: Float, rawY: Float, valid: Boolean, timestamp: Long) {
        val step = dt.coerceIn(0f, 0.25f)
        val fresh = valid && timestamp > 0L && rawX.isFinite() && rawY.isFinite()
        if (!fresh) {
            if (hasSample && blinkHold < BLINK_HOLD_S) {
                blinkHold += step
                active = true
            } else {
                active = false
            }
            return
        }

        if (timestamp == lastTimestamp) {
            staleTime += step
            if (staleTime > STALE_TIMEOUT_S) {
                active = false
            }
            return
        }
        lastTimestamp = timestamp
        staleTime = 0f

        val cx = rawX.coerceIn(-MAX_AIM, MAX_AIM)
        val cy = rawY.coerceIn(-MAX_AIM, MAX_AIM)

        // Reject transient downward eyelid-closure droop during natural blinks.
        if (hasSample && cy < BLINK_DROP_Y && (y - cy) > BLINK_JUMP_Y && blinkHold < BLINK_HOLD_S) {
            blinkHold += step
            active = true
            return
        }
        blinkHold = 0f

        if (!hasSample || !active || step <= 0f) {
            x = cx
            y = cy
            hasSample = true
            active = true
            return
        }

        val speed = hypot(cx - x, cy - y) / max(step, 1f / 240f)
        val cutoff = (MIN_CUTOFF_HZ + SPEED_GAIN * max(0f, speed - DEAD_SPEED)).coerceAtMost(MAX_CUTOFF_HZ)
        val alpha = 1f - exp((-2.0 * PI * cutoff * step).toFloat())
        x = (x + (cx - x) * alpha).coerceIn(-MAX_AIM, MAX_AIM)
        y = (y + (cy - y) * alpha).coerceIn(-MAX_AIM, MAX_AIM)
        active = true
    }
}

/**
 * Schmitt-trigger pinch detector across both hands so controllerless players can rest
 * either hand comfortably in their lap, pinch to sweep-lock with their eyes, and release to fire.
 */
internal class HandPinchTrigger {
    companion object {
        const val ENGAGE = 0.68f
        const val RELEASE = 0.42f
        const val AUTO_RELEASE_S = 2.4f
        private const val LOSS_GRACE_S = 0.12f
    }

    private class HandState {
        var active = false
        var missingTime = 0f
        var holdTime = 0f
        var autoUnstuck = false

        fun update(dt: Float, ready: Boolean, value: Float, auto: Boolean): Boolean {
            if (!auto) autoUnstuck = false
            if (!ready || !value.isFinite()) {
                if (active || autoUnstuck) {
                    missingTime += dt
                    if (missingTime >= LOSS_GRACE_S) {
                        active = false
                        holdTime = 0f
                        autoUnstuck = false
                        missingTime = 0f
                    }
                }
                return active
            }
            missingTime = 0f
            if (autoUnstuck) {
                if (value <= RELEASE) {
                    autoUnstuck = false
                } else {
                    active = false
                    holdTime = 0f
                    return false
                }
            }
            val next = if (active) value > RELEASE else value >= ENGAGE
            if (!next) {
                active = false
                holdTime = 0f
                return false
            }
            holdTime += dt
            if (auto && holdTime > AUTO_RELEASE_S) {
                active = false
                holdTime = 0f
                autoUnstuck = true
                return false
            }
            active = true
            return true
        }

        fun reset() {
            active = false
            missingTime = 0f
            holdTime = 0f
            autoUnstuck = false
        }
    }

    private val left = HandState()
    private val right = HandState()

    var pinched = false
        private set
    var pinchDuration = 0f
        private set

    fun reset() {
        left.reset()
        right.reset()
        pinched = false
        pinchDuration = 0f
    }

    fun update(
        dt: Float,
        leftReady: Boolean, leftValue: Float,
        rightReady: Boolean, rightValue: Float,
        auto: Boolean = false
    ): Boolean {
        val step = dt.coerceIn(0f, 0.25f)
        val l = left.update(step, leftReady, leftValue, auto)
        val r = right.update(step, rightReady, rightValue, auto)
        pinched = l || r
        pinchDuration = if (pinched) max(left.holdTime, right.holdTime) else 0f
        return pinched
    }
}

/**
 * Adaptive seated <-> standing eye-height tracker.
 *
 * Keeps the horizon and flight origin rock-steady during normal small head motion (< 14-18 cm),
 * while smoothly gliding originY to match the user's real eye height whenever they sit down
 * or stand up (both in menus and mid-flight).
 */
internal class PostureHeight {
    companion object {
        private const val MENU_DEADBAND_M = 0.14f
        private const val FLIGHT_DEADBAND_M = 0.18f
        private const val MENU_HOLD_S = 0.40f
        private const val FLIGHT_HOLD_S = 0.65f
        private const val INSTANT_MENU_SHIFT_M = 0.34f
        private const val GLIDE_RATE = 2.6f
        private const val MAX_SPEED_MPS = 0.72f
        private const val SETTLE_M = 0.012f
    }

    var originY = 0f
        private set
    private var driftTime = 0f
    private var adapting = false

    fun reset(eyeStageY: Float) {
        originY = eyeStageY
        driftTime = 0f
        adapting = false
    }

    /** Returns incremental vertical adjustment (in meters) to apply to the flight origin Y. */
    fun update(dt: Float, headStageY: Float, inMenu: Boolean): Float {
        if (!headStageY.isFinite()) return 0f
        val step = dt.coerceIn(0f, 0.25f)
        val dy = headStageY - originY
        val absDy = abs(dy)
        if (!adapting) {
            val deadband = if (inMenu) MENU_DEADBAND_M else FLIGHT_DEADBAND_M
            val hold = if (inMenu) MENU_HOLD_S else FLIGHT_HOLD_S
            if (absDy <= deadband) {
                driftTime = 0f
                return 0f
            }
            if (inMenu && absDy >= INSTANT_MENU_SHIFT_M) {
                adapting = true
                driftTime = 0f
            } else {
                driftTime += step
                if (driftTime < hold) return 0f
                adapting = true
                driftTime = 0f
            }
        }
        if (absDy <= SETTLE_M) {
            originY = headStageY
            adapting = false
            return dy
        }
        if (step <= 0f) return 0f
        val rawDelta = dy * (1f - exp(-GLIDE_RATE * step))
        val limit = MAX_SPEED_MPS * step
        val clamped = rawDelta.coerceIn(-limit, limit)
        val delta = if (abs(clamped) > absDy) dy else clamped
        originY += delta
        return delta
    }
}

/**
 * Shared geometry and 3D ray hit-testing for the elevated look-down flight controls bar.
 * Button widths and spacing match `Controls` in `Panels.kt` 1:1 inside the `900.dp × 112.dp` panel.
 */
internal object DeckBar {
    const val WIDTH_DP = 900
    const val HEIGHT_DP = 112
    const val WIDTH_M = 1.64f
    const val HEIGHT_M = WIDTH_M * HEIGHT_DP / WIDTH_DP
    const val CENTER_X = 0f
    const val CENTER_Y = -1.06f
    const val CENTER_Z = -2.18f
    const val PITCH_RAD = -0.43f

    const val SLOT_PAUSE_W = 136
    const val SLOT_MODE_W = 196
    const val SLOT_CENTER_W = 136
    const val SLOT_HOME_W = 144
    const val SLOT_GAP_DP = 10

    // Total inner row = 136 + 10 + 196 + 10 + 136 + 10 + 144 = 642 dp centered in 900 dp -> starts at 129 dp.
    private const val ROW_LEFT_DP = (WIDTH_DP - (SLOT_PAUSE_W + SLOT_MODE_W + SLOT_CENTER_W + SLOT_HOME_W + 3 * SLOT_GAP_DP)) * 0.5f
    private const val SPLIT_0_1 = ROW_LEFT_DP + SLOT_PAUSE_W + SLOT_GAP_DP * 0.5f // 270 dp
    private const val SPLIT_1_2 = SPLIT_0_1 + SLOT_GAP_DP + SLOT_MODE_W             // 476 dp
    private const val SPLIT_2_3 = SPLIT_1_2 + SLOT_GAP_DP + SLOT_CENTER_W           // 622 dp
    private const val ROW_RIGHT_DP = ROW_LEFT_DP + 642f                             // 771 dp

    fun hitSlot(u: Float, v: Float, expanded: Boolean): Int {
        if (!u.isFinite() || !v.isFinite()) return -1
        val xDp = u * WIDTH_DP
        val yDp = v * HEIGHT_DP
        if (!expanded) {
            // Collapsed 96x48 dp pause pill centered at (450, 56) with comfortable gaze padding.
            return if (xDp in 388f..512f && yDp in 18f..94f) 0 else -1
        }
        if (yDp !in 12f..100f) return -1
        return when {
            xDp in (ROW_LEFT_DP - 8f)..<SPLIT_0_1 -> 0
            xDp in SPLIT_0_1..<SPLIT_1_2 -> 1
            xDp in SPLIT_1_2..<SPLIT_2_3 -> 2
            xDp in SPLIT_2_3..(ROW_RIGHT_DP + 8f) -> 3
            else -> -1
        }
    }
}

/**
 * Intersect a 3D ray (origin P, direction D) in calibrated `FlightOrigin` space with the
 * tilted look-down `Controls` panel (`Quat(xAxis, PITCH_RAD)` at `CENTER`), writing normalized
 * panel coordinates `(u in 0..1 left-to-right, v in 0..1 top-to-bottom)` into `out`.
 */
internal fun projectRayToDeck(
    originX: Float, originY: Float, originZ: Float,
    dirX: Float, dirY: Float, dirZ: Float,
    out: FloatArray
): Boolean {
    if (!originX.isFinite() || !originY.isFinite() || !originZ.isFinite() ||
        !dirX.isFinite() || !dirY.isFinite() || !dirZ.isFinite()
    ) return false
    val cosP = cos(DeckBar.PITCH_RAD)
    val sinP = sin(DeckBar.PITCH_RAD)
    // Panel front normal N = Quat(xAxis, pitch) * (0, 0, 1) = (0, -sinP, cosP).
    val ny = -sinP
    val nz = cosP
    val denom = dirY * ny + dirZ * nz
    if (denom >= -0.08f) return false
    val dx = DeckBar.CENTER_X - originX
    val dy = DeckBar.CENTER_Y - originY
    val dz = DeckBar.CENTER_Z - originZ
    val t = (dy * ny + dz * nz) / denom
    if (!t.isFinite() || t <= 0.1f) return false
    val hx = t * dirX - dx
    val hy = t * dirY - dy
    val hz = t * dirZ - dz
    // Panel local +Y axis U = (0, cosP, sinP); Compose v=0 is top (+HEIGHT_M/2), v=1 is bottom (-HEIGHT_M/2).
    val localY = hy * cosP + hz * sinP
    out[0] = 0.5f + hx / DeckBar.WIDTH_M
    out[1] = 0.5f - localY / DeckBar.HEIGHT_M
    return true
}

/**
 * Dual head-pitch + eye-gaze tracker for the look-down `Controls` bar with jitter smoothing,
 * slight-nod + downward-eye trigger, and a 0.38s reading/blink hold timer.
 */
internal class DeckGazeTracker {
    companion object {
        private const val HEAD_OPEN_Y = -0.30f
        private const val HEAD_STAY_Y = -0.21f
        private const val HEAD_NOD_GUARD_Y = -0.05f
        private const val EYE_OPEN_Y = -0.37f
        private const val EYE_STAY_Y = -0.27f
        private const val HOLD_S = 0.38f
        private const val SMOOTH_RATE = 20f
    }

    private val uvBuf = FloatArray(2)
    private var hasUv = false
    private var holdTime = 0f

    var lookingDown = false
        private set
    var u = 0.5f
        private set
    var v = 0.5f
        private set
    var gazeOnBar = false
        private set
    var gazeVisible = false
        private set
    var hoveredSlot = -1
        private set

    fun reset() {
        hasUv = false
        holdTime = 0f
        lookingDown = false
        u = 0.5f
        v = 0.5f
        gazeOnBar = false
        gazeVisible = false
        hoveredSlot = -1
    }

    fun update(
        dt: Float,
        inMenu: Boolean,
        headX: Float, headY: Float, headZ: Float,
        headDirX: Float, headDirY: Float, headDirZ: Float,
        eyeActive: Boolean = false,
        eyeX: Float = headX, eyeY: Float = headY, eyeZ: Float = headZ,
        eyeDirX: Float = headDirX, eyeDirY: Float = headDirY, eyeDirZ: Float = headDirZ
    ) {
        if (inMenu) {
            reset()
            return
        }
        val step = dt.coerceIn(0f, 0.25f)
        val rx = if (eyeActive) eyeX else headX
        val ry = if (eyeActive) eyeY else headY
        val rz = if (eyeActive) eyeZ else headZ
        val rdx = if (eyeActive) eyeDirX else headDirX
        val rdy = if (eyeActive) eyeDirY else headDirY
        val rdz = if (eyeActive) eyeDirZ else headDirZ

        val hit = projectRayToDeck(rx, ry, rz, rdx, rdy, rdz, uvBuf) &&
            uvBuf[0] in -0.35f..1.35f && uvBuf[1] in -1.25f..2.25f
        if (hit) {
            if (!hasUv || step <= 0f) {
                u = uvBuf[0]
                v = uvBuf[1]
                hasUv = true
            } else {
                val alpha = 1f - exp(-SMOOTH_RATE * step)
                u += (uvBuf[0] - u) * alpha
                v += (uvBuf[1] - v) * alpha
            }
        } else {
            hasUv = false
        }

        gazeOnBar = hasUv && u in -0.04f..1.04f && v in -0.25f..1.25f
        gazeVisible = hasUv && u in 0f..1f && v in 0f..1f

        val openTrigger = headDirY < HEAD_OPEN_Y ||
            (headDirY < HEAD_NOD_GUARD_Y && (gazeOnBar || (eyeActive && eyeDirY < EYE_OPEN_Y)))
        if (openTrigger) {
            lookingDown = true
            holdTime = HOLD_S
        } else if (lookingDown) {
            val leaving = headDirY > HEAD_STAY_Y && !gazeOnBar && (!eyeActive || eyeDirY > EYE_STAY_Y)
            if (!leaving) {
                holdTime = HOLD_S
            } else {
                holdTime -= step
                if (holdTime <= 0f) {
                    lookingDown = false
                    holdTime = 0f
                }
            }
        }

        hoveredSlot = if (hasUv) DeckBar.hitSlot(u, v, lookingDown) else -1
    }
}

/**
 * Deduplicates hardware lap-pinch / trigger clicks on the look-down `Controls` bar against
 * Compose `.clickable` pointer-up callbacks across any hold duration, and suppresses stray
 * weapon firing until the activating press is fully released.
 */
internal class DeckClickGate {
    companion object {
        private const val POST_RELEASE_COOLDOWN_S = 0.45f
    }

    private var wasPressed = false
    private var pressConsumed = false
    private var cooldown = 0f
    var suppressingWeapon = false
        private set

    fun reset() {
        wasPressed = false
        pressConsumed = false
        cooldown = 0f
        suppressingWeapon = false
    }

    /** Returns the deck slot (`0..3`) activated on a fresh hardware press, or `-1`. */
    fun update(dt: Float, hoveredSlot: Int, hardwarePressed: Boolean): Int {
        val step = dt.coerceIn(0f, 0.25f)
        if (!hardwarePressed) {
            pressConsumed = false
            suppressingWeapon = false
            if (cooldown > 0f) cooldown = (cooldown - step).coerceAtLeast(0f)
            wasPressed = false
            return -1
        }
        if (pressConsumed) {
            // Pin cooldown until after release so Compose's pointer-up .clickable never double-toggles.
            cooldown = POST_RELEASE_COOLDOWN_S
            wasPressed = true
            return -1
        }
        if (cooldown > 0f) cooldown = (cooldown - step).coerceAtLeast(0f)
        val rising = !wasPressed
        wasPressed = true
        if (rising && hoveredSlot >= 0 && cooldown <= 0f) {
            pressConsumed = true
            suppressingWeapon = true
            cooldown = POST_RELEASE_COOLDOWN_S
            return hoveredSlot
        }
        return -1
    }

    /** Returns true only for standalone Compose `.clickable` events not already handled by hardware press. */
    fun allowComposeClick(): Boolean {
        if (pressConsumed || cooldown > 0f) return false
        cooldown = POST_RELEASE_COOLDOWN_S
        return true
    }
}
