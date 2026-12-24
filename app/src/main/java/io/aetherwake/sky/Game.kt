package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GamePhase.*
import kotlin.math.*

/** A 16:37 reference flight followed by an 18:23 second act. The viewer stays inertial. */
class Game {
    companion object {
        const val DURATION = 2100f
        const val SLOPE_X = .4452287f
        const val SLOPE_Y = .2679492f
        const val MAX_LOCKS = 8
    }

    var onCue: (GameCue) -> Unit = {}
    internal var sounding: GameObject? = null
        private set

    // The callback runs in the same game step. Snapshot the cause of each hit,
    // including the second side of a hull breaking in the same frame.
    internal fun cueAt(cue: GameCue, source: GameObject) {
        val previous = sounding
        sounding = source
        try { onCue(cue) } finally { sounding = previous }
    }
    private val world = ArrayList<GameObject>(72)
    val objects: List<GameObject> get() = world
    private val tracks = Array(GameKind.entries.size) { arrayOfNulls<GameObject>(48) }
    private var id = 0
    private var frame = 0
    private val route = GameRoute(this)
    private val weapons = GameCombat(this)
    private var clock = 0.0
    private var immunity = 0f
    private var calfImmunity = 0f
    private var phrase = -1
    private var heard = 0f
    private var answeredAt = -10f
    internal var listening = false
        private set
    private var counted = 0
    private var killed = 0
    private var checkpoint: Checkpoint? = null

    var phase = TITLE
        private set
    var chapter = GameChapter.NIGHT
        private set
    var time = 0f
        private set
    var phaseTime = 0f
        private set
    val chapterTime get() = time - chapter.start
    val progress get() = if (phase == TITLE) 0f else time / DURATION
    val showReport get() = !menu && (time in 770f..<780f || (score > 0 && time in 997f..<1002f))
    val harbourPass get() = !menu && time in 14f..<24f
    val cinematic get() = time < 42f || time in 264f..277f || time in 483f..494.8f ||
        (time in 533f..620f && (!listening || time in 590f..609f)) ||
        time in 734f..780f || time in 885.5f..889f ||
        time in 921f..925f || time in 970f..1006f || time in 1543f..1553f ||
        time in 2023f..2035f || time >= 2080f

    /** Close focus belongs to the subjects, never to a change in headset FOV. */
    val eyePass get() = pulse(time, 262f, 267f, 274f, 279f) +
        pulse(time, 589f, 597f, 606f, 613f) +
        pulse(time, 884.8f, 886.55f, 888.05f, 889.65f) +
        pulse(time, 920.5f, 922.4f, 924.4f, 925.6f)
    var distance = 0f
        private set
    var dawn = 0f
        internal set
    var storm = 0f
        internal set
    var speed = 0f
        internal set
    var dive = 0f
        internal set
    var flap = 0f
        internal set
    var bossActive = false
        internal set
    var bossHp = 1f
        internal set
    var escortHp = 5
        private set
    val escorting get() = !menu && (chapter == GameChapter.FROST || chapter == GameChapter.ASH)
    /** Safe side of the next sweeping attack. Left is negative, zero means no warning. */
    var evadeSide = 0f
        internal set
    internal var lastEvadeSide = 0f
        private set
    val beamWarning get() = evadeSide != 0f
    /** Signed authored flight-path curvature in [-1, 1]. Positive curves RIGHT (+X ahead). */
    var courseTurn = 0f
        internal set
    /** Gently integrated heading offset in radians for sky-dome parallax during turns. */
    var courseHeading = 0f
        internal set
    /** Lateral curve deflection (m) at forward depth (> 0). Positive bends ahead-RIGHT (+X). */
    fun curveOffset(depth: Float): Float {
        val d = depth.coerceIn(0f, 100f)
        return courseTurn * .0030f * d * d
    }
    internal var instruction = ""
    internal var assisted = false
        private set
    val objective: String get() = when {
        phase == LOST && escortHp == 0 -> "鲸犊失散"
        phase == LOST && hp == 0 -> "航程中断"
        phase == LOST -> when (chapter) {
            GameChapter.CURRENT -> "巨鳐封住了洋流"
            GameChapter.ZENITH -> "天锁仍未解开"
            GameChapter.ECLIPSE -> "日轮仍在燃烧"
            else -> "熔炉仍在运转"
        }
        phase == WON -> "鲸群抵达星海"
        evadeSide != 0f -> "闪避光束 · 瞄准蓄能体"
        escorting && objects.any { it.escortThreat } -> "优先拦截鱼雷"
        // The first two incoming shots arrive before the wing has passed.
        // Keep the release instruction visible through that warning.
        danger > .48f && time in 51.5f..66f && !assisted && bestChain == 0 ->
            if (locked) "松开发射导弹 · 拦截来弹" else "眼追轻捏 · 按住扳机或拖动拦截"
        danger > .48f -> "扫过标记 · 拦截来弹"
        else -> instruction
    }

    var hp = 5
        private set
    var score = 0
        private set
    var combo = 0
        private set
    var bestCombo = 0
        private set
    var hits = 0
        private set
    var bestChain = 0
        private set
    // There are gaze-only passages with no attack targets at all.
    val fought get() = counted > 0
    var songs = 0
        private set
    var replies = 0
        private set
    val killRate get() = if (counted == 0) 0 else (100 * killed / counted).coerceAtMost(100)
    val grade: String get() = when {
        killRate >= 95 && hits <= 4 && bestChain == MAX_LOCKS -> "S"
        killRate >= 80 && hits <= 12 && bestChain >= 5 -> "A"
        killRate >= 60 && bestChain >= 3 -> "B"
        else -> "C"
    }

    /** Positive turns to port. Excludes the roll about the flight axis. */
    var turnIntent = 0f
        internal set
    var danger = 0f
        internal set
    var lastHurt = 0f
        private set
    var aimX = 0f
        private set
    var aimY = 0f
        private set
    val focused get() = weapons.focused
    val locked get() = lockCount > 0
    val lockCount get() = weapons.locks.size
    val charge get() = lockCount.toFloat() / MAX_LOCKS
    val demoAimX get() = weapons.demoX
    val demoAimY get() = weapons.demoY
    val canRetry get() = phase == LOST && checkpoint != null
    internal lateinit var dragon: GameObject
    internal val menu get() = phase == TITLE || phase == LOST || phase == WON

    private data class Checkpoint(
        val chapter: GameChapter, val distance: Float, val score: Int = 0, val combo: Int = 0,
        val bestCombo: Int = 0, val chain: Int = 0, val hits: Int = 0,
        val counted: Int = 0, val killed: Int = 0, val songs: Int = 0, val replies: Int = 0
    )

    init { frame(0f, false, false) }

    /** Chapter selection starts a new run. Retry restores the score *before* the failed chapter. */
    fun start(chapter: GameChapter = GameChapter.NIGHT) = restore(Checkpoint(chapter, 0f))

    fun retry() {
        if (canRetry) restore(checkNotNull(checkpoint))
    }

    private fun restore(saved: Checkpoint) {
        checkpoint = saved
        chapter = saved.chapter
        phase = chapter.phase
        clock = chapter.start.toDouble()
        time = chapter.start
        phaseTime = time - GameChapter.entries.first { it.phase == phase }.start
        distance = saved.distance
        score = saved.score
        combo = saved.combo
        bestCombo = saved.bestCombo
        bestChain = saved.chain
        hits = saved.hits
        killed = saved.killed
        counted = saved.counted
        songs = saved.songs
        replies = saved.replies
        hp = 5
        escortHp = 5
        calfImmunity = 0f
        phrase = -1
        heard = 0f
        answeredAt = -10f
        lastHurt = 0f
        immunity = 0f
        aimX = 0f
        aimY = 0f
        evadeSide = 0f
        lastEvadeSide = 0f
        courseTurn = 0f
        courseHeading = 0f
        assisted = false
        weapons.reset()
        tracks.forEach { it.fill(null) }
        frame(0f, false, false)
    }

    /**
     * 'firing' is held-trigger state. An assisted pilot may still override it with a manual hold.
     * Flight trajectory runs on a pure authored cinematic rail: aimX/aimY control targeting,
     * locking, whale-song listening and subtle head glance only, never flight path or bank.
     */
    fun step(
        dt: Float,
        aimX: Float,
        aimY: Float,
        firing: Boolean,
        auto: Boolean = false,
        eyeAssisted: Boolean = false
    ) {
        if (!dt.isFinite() || dt <= 0f) return
        assisted = auto && !firing
        if (aimX.isFinite()) this.aimX = aimX.coerceIn(-1f, 1f)
        if (aimY.isFinite()) this.aimY = aimY.coerceIn(-1f, 1f)
        val elapsed = min(dt, .25f)
        val steps = ceil(elapsed * 60f).toInt().coerceAtLeast(1)
        repeat(steps) { frame(elapsed / steps, firing, auto, eyeAssisted) }
        if (!menu) weapons.pilot(elapsed)
    }

    private fun frame(dt: Float, firing: Boolean, auto: Boolean, eyeAssisted: Boolean = false) {
        val previous = time
        phaseTime += dt
        lastHurt = max(0f, lastHurt - dt / .55f)
        if (!menu) {
            clock += dt
            time = min(DURATION, clock.toFloat())
            val next = GameChapter.entries.getOrNull(chapter.ordinal + 1)
            if (next != null && time >= next.start) {
                chapter = next
                if (phase != next.phase) phaseTime = time - next.start
                phase = next.phase
                checkpoint = Checkpoint(next, distance, score, combo, bestCombo, bestChain, hits, counted, killed, songs, replies)
                hp = min(5, hp + 2)
                escortHp = 5
                calfImmunity = 0f
            }
            immunity = max(0f, immunity - dt)
            calfImmunity = max(0f, calfImmunity - dt)
        }
        frame++
        world.clear()
        danger = 0f
        listening = false
        lastEvadeSide = evadeSide
        evadeSide = 0f
        bossActive = false
        bossHp = 1f
        instruction = ""
        dragon = actor(DRAGON, 0, 1.84f, dt)
        if (menu) {
            route.portrait()
            return
        }
        route.fly(dt, previous)
        distance += speed * dt
        weapons.advance(dt, firing, auto, eyeAssisted)
        world.removeAll { it.expired || it.fastenedTo?.expired == true }
        if (hp == 0 || escortHp == 0 || route.failed || time >= DURATION) {
            val won = hp > 0 && escortHp > 0 && !route.failed
            phase = if (won) WON else LOST
            if (won) score += hp * 250
            weapons.reset()
            evadeSide = 0f
            lastEvadeSide = 0f
            courseTurn = 0f
            courseHeading = 0f
            bossActive = false
            danger = 0f
            phaseTime = 0f
            frame++
            world.clear()
            dragon = actor(DRAGON, 0, 1.84f, 0f)
            route.portrait()
            onCue(if (won) GameCue.WIN else GameCue.LOSE)
        }
    }

    /**
     * A track slot persists between adjacent samples. The stamp differentiates successive
     * formations. Keep a destroyed subject's tombstone until its cue ends to avoid respawning.
     */
    internal fun actor(
        kind: GameKind, slot: Int, size: Float, dt: Float, hp: Int = 0, stamp: Int = 0
    ): GameObject {
        val bank = tracks[kind.ordinal]
        val prev = bank[slot]
        val obj = if (prev != null && prev.frame >= frame - 1 && prev.stamp == stamp) prev
        else GameObject(id++, kind, size, hp, slot).also {
            it.stamp = stamp
            bank[slot] = it
        }
        obj.frame = frame
        obj.fastenedTo = null
        obj.size = size
        obj.age += dt
        obj.flash = max(0f, obj.flash - 5f * dt)
        obj.targetable = false
        obj.focused = false
        if (!obj.expired) world.add(obj)
        return obj
    }

    internal fun present(obj: GameObject) = !obj.expired && obj.frame == frame

    internal fun effect(kind: GameKind, size: Float, hp: Int, slot: Int) =
        GameObject(id++, kind, size, hp, slot)

    internal fun show(obj: GameObject) {
        obj.frame = frame
        obj.focused = false
        world.add(obj)
    }

    internal fun target(obj: GameObject) {
        if (obj.expired || obj.z > -4.5f || abs(obj.nx) > 1.04f || abs(obj.ny) > 1.04f) return
        obj.targetable = true
        if (!obj.counted) {
            obj.counted = true
            counted++
        }
    }

    internal fun chain(count: Int) {
        bestChain = max(bestChain, count)
    }

    /** Follow a point attached to a live whale. Brief dips outside the angular
     * tolerance decay progress rather than throwing away an entire phrase. */
    internal fun listen(signal: GameObject, key: Int, dt: Float, prompt: String, duration: Float = 1.3f) {
        listening = true
        if (phrase != key) {
            songs++
            phrase = key
            heard = 0f
        }
        if (heard < duration) {
            if (hypot(aimX - signal.nx, aimY - signal.ny) < .32f) heard += dt
            else heard = max(0f, heard - .48f * dt)
            if (heard >= duration) {
                replies++
                answeredAt = time
                score += 500
                hp = min(5, hp + 1)
                onCue(GameCue.ANSWER)
            }
        }
        if (heard < duration) {
            instruction = prompt
            signal.trail *= .68f + .28f * sin(time * 3.4f)
        } else {
            // Mark the successful answer only once, then leave the sky clear
            // for the rest of the phrase while the sound decays.
            val since = time - answeredAt
            instruction = if (since <= 1.49f) "鲸歌共鸣" else ""
            signal.trail *= 1f - ramp(since, .35f, 1.85f)
        }
    }

    internal fun hit(obj: GameObject) {
        if (obj.expired || obj.hp <= 0) return
        obj.hp--
        obj.flash = 1f
        score += 10
        if (obj.hp > 0) {
            cueAt(GameCue.HIT, obj)
            return
        }
        if (obj.counted) {
            killed++
            combo++
            bestCombo = max(bestCombo, combo)
            // Give a pilot surviving a long boss fight a fair start on the next leg.
            val engine = obj.kind == TURRET && obj.maxHp >= 16
            if (obj.kind == CORE) hp = min(5, hp + 2)
            else if (engine || obj.kind == COVER || combo % 16 == 0) hp = min(5, hp + 1)
        }
        val points = when (obj.kind) {
            DRONE, JELLY -> 120
            CORE -> 1000
            TURRET, ANCHOR, COVER -> 300
            else -> 40
        }
        score += points * (1 + min(3, combo / 6))
        obj.expired = true
        weapons.burst(obj, min(14f, obj.size * 1.75f))
        val released = obj.kind == ANCHOR && obj.slot == 6 && obj.maxHp == 6 &&
            world.any { it.kind == CHAIN && it.fastenedTo === obj }
        cueAt(if (released) GameCue.SNAP else GameCue.BREAK, obj)
    }

    internal fun hurt() {
        if (immunity > 0f || hp == 0) return
        combo = 0
        hp--
        hits++
        immunity = 3f
        lastHurt = 1f
        dragon.flash = 1f
        onCue(GameCue.HURT)
    }

    internal fun fire(source: GameObject, missile: Boolean = false) = weapons.fire(source, missile)
    internal fun torpedo(source: GameObject, calf: GameObject) = weapons.fire(source, true, calf)
    internal fun hurtCalf(calf: GameObject) {
        if (!escorting || calfImmunity > 0f || escortHp == 0) return
        escortHp--
        calfImmunity = 2f
        combo = 0
        calf.flash = 1f
        onCue(GameCue.HURT)
    }
    internal fun blast(source: GameObject, size: Float) = weapons.burst(source, size)
}
