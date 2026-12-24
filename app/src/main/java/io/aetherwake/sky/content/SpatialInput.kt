package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal object TrackingPermissions {
    const val EYE = "com.picovr.permission.EYE_TRACKING"
    const val HAND = "com.picovr.permission.HAND_TRACKING"
    val ALL = arrayOf(EYE, HAND)
}

/**
 * Intersect a 3D ray (origin P, direction D) in the calibrated flight frame (-Z forward)
 * with the target/reticle projection plane at z = -SweepAim.MARK_DEPTH and normalize to
 * Game aim coordinates in [-1, 1]. Returns null when the ray points away from the plane.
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
    out[0] = (hitX / (SweepAim.MARK_DEPTH * Game.SLOPE_X)).coerceIn(-1f, 1f)
    out[1] = (hitY / (SweepAim.MARK_DEPTH * Game.SLOPE_Y)).coerceIn(-1f, 1f)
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

        val cx = rawX.coerceIn(-1f, 1f)
        val cy = rawY.coerceIn(-1f, 1f)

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
        x = (x + (cx - x) * alpha).coerceIn(-1f, 1f)
        y = (y + (cy - y) * alpha).coerceIn(-1f, 1f)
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
        private const val LOSS_GRACE_S = 0.12f
    }

    private class HandState {
        var active = false
        var missingTime = 0f

        fun update(dt: Float, ready: Boolean, value: Float): Boolean {
            if (!ready || !value.isFinite()) {
                if (active) {
                    missingTime += dt
                    if (missingTime >= LOSS_GRACE_S) {
                        active = false
                        missingTime = 0f
                    }
                }
                return active
            }
            missingTime = 0f
            active = if (active) value > RELEASE else value >= ENGAGE
            return active
        }

        fun reset() {
            active = false
            missingTime = 0f
        }
    }

    private val left = HandState()
    private val right = HandState()

    var pinched = false
        private set

    fun reset() {
        left.reset()
        right.reset()
        pinched = false
    }

    fun update(
        dt: Float,
        leftReady: Boolean, leftValue: Float,
        rightReady: Boolean, rightValue: Float
    ): Boolean {
        val step = dt.coerceIn(0f, 0.25f)
        val l = left.update(step, leftReady, leftValue)
        val r = right.update(step, rightReady, rightValue)
        pinched = l || r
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
