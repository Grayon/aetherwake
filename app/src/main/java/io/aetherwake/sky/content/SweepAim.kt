package io.aetherwake.sky.content

import io.aetherwake.sky.Game

/** Only the provider writes levels. Hand off all A/X edges in delivery order and
 * advance the weapon by at most one transition per frame, even for short taps. */
internal class ControllerButtons {
    enum class Press { ACTION, CHANGE }
    data class Frame(val presses:List<Press>, val trigger:Boolean)

    private var generation=0L
    private var listening=false
    private var actionDown=false
    private var changeDown=false
    private var triggerDown=false
    private var presses=mutableListOf<Press>()
    private var transitions=0
    private var firing=false
    private var triggerBlocked=false

    @Synchronized fun start():Long {
        listening=true
        return ++generation
    }

    @Synchronized fun stop() {
        listening=false
        disarm()
    }

    // A restarted provider may first report buttons held during suspension.
    // A neutral sample rearms each independently.
    @Synchronized fun disarm() {
        actionDown=true
        changeDown=true
        triggerDown=true
        discard()
    }

    // Keep the most recent levels as the baseline during loading and recovery.
    @Synchronized fun discard() {
        presses.clear()
        transitions=0
        firing=false
        triggerBlocked=triggerDown
    }

    @Synchronized fun offer(token:Long, action:Boolean, change:Boolean, trigger:Boolean) {
        if(!listening || token!=generation)return
        if(action && !actionDown)presses.add(Press.ACTION)
        if(change && !changeDown)presses.add(Press.CHANGE)
        if(triggerBlocked) {
            if(!trigger)triggerBlocked=false
        } else if(trigger!=triggerDown)transitions++
        actionDown=action
        changeDown=change
        triggerDown=trigger
    }

    @Synchronized fun take():Frame {
        val consumed=if(presses.isEmpty())emptyList() else presses.also { presses=mutableListOf() }
        if(transitions>0) {
            firing=!firing
            transitions--
        }
        return Frame(consumed,firing)
    }
}

/**
 * Convert a press on the existing transparent instrument panel into a ray
 * through the marker plane. Both planes live in the calibrated flight frame.
 * Controller users keep steering with their head even if the ray hits the UI.
 * All state is read on the main thread, once per game frame.
 */
internal class SweepAim {
    companion object {
        const val WIDTH_DP = 1080
        const val HEIGHT_DP = 594
        const val WIDTH = 2.77f
        const val HEIGHT = WIDTH * HEIGHT_DP / WIDTH_DP
        const val DEPTH = 2.14f
        const val RISE = .017f
        const val MARK_DEPTH = 4.13f
    }

    private var offsetX = 0f
    private var offsetY = 0f
    private var scaleX = WIDTH / (DEPTH * Game.SLOPE_X)
    private var scaleY = HEIGHT / (DEPTH * Game.SLOPE_Y)
    private var down = false
    private var pending = false
    private var pointerX = 0f
    private var pointerY = 0f
    private var returnTime = 0f
    var x = 0f
        private set
    var y = 0f
        private set
    var firing = false
        private set

    init { eye(0f, 0f, 0f) }

    fun eye(x: Float, y: Float, z: Float) {
        val ratio = (MARK_DEPTH + z) / (DEPTH + z).coerceAtLeast(.1f)
        offsetX = x * (1f - ratio) / (MARK_DEPTH * Game.SLOPE_X)
        offsetY = (y * (1f - ratio) + RISE * ratio) / (MARK_DEPTH * Game.SLOPE_Y)
        scaleX = WIDTH * ratio / (MARK_DEPTH * Game.SLOPE_X)
        scaleY = HEIGHT * ratio / (MARK_DEPTH * Game.SLOPE_Y)
    }

    fun press(u: Float, v: Float) {
        if (!u.isFinite() || !v.isFinite()) return
        down = true
        move(u, v)
    }

    fun move(u: Float, v: Float) {
        if (!down || !u.isFinite() || !v.isFinite()) return
        pointerX = (offsetX + (u - .5f) * scaleX).coerceIn(-1f, 1f)
        pointerY = (offsetY + (.5f - v) * scaleY).coerceIn(-1f, 1f)
        // A press and release between frames still gets one weapon sample.
        pending = true
    }

    fun release() { down = false }

    fun reset() {
        down = false
        pending = false
        firing = false
        returnTime = 0f
    }

    fun sample(dt: Float, gazeX: Float, gazeY: Float, trigger: Boolean) {
        if (trigger) reset()
        firing = trigger || down || pending
        if (down || pending) {
            x = pointerX
            y = pointerY
            pending = false
            returnTime = .18f
        } else if (returnTime > 0f) {
            val fraction = (dt / returnTime).coerceIn(0f, 1f)
            x += (gazeX - x) * fraction
            y += (gazeY - y) * fraction
            returnTime -= dt
        } else {
            x = gazeX
            y = gazeY
        }
    }
}
