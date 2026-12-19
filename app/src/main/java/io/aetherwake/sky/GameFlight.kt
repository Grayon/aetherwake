package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GamePhase.*
import kotlin.math.*

/**
 * The viewer always keeps an inertial horizon. Only the mount banks, rolls and changes its
 * chase distance. The velocity of the cloud deck sells a dive without moving the headset.
 */
internal class GameFlight(private val g: Game) {
    companion object {
        // Same frame as the timber deck, fixed toes in the seated pose.
        const val DOCK_SIZE=5.72f
        const val TOE_DROP=.2588f
        private const val MAX_ROLL_ACC = 3.0f
        private const val MAX_ROLL_RATE = 1.05f
        private const val MAX_LAT_ACC = 5.8f
        private const val MAX_LAT_VEL = 2.4f
        fun dockX(push:Float)=.339f-.109f*push
        fun dockY(push:Float)=.257f-.229f*push
        fun dockZ(push:Float)=-2.192f+.121f*push
        fun dockYaw(push:Float)=1.58f-.701f*push
    }

    private var courseTurnVel = 0f
    private var beamBlend = 0f
    private var evadeCmdX = 0f
    private var evadePosX = 0f
    private var evadeVelX = 0f
    private var evadeRoll = 0f
    private var evadeRollVel = 0f
    private var leadX = 0f
    private var leadVelX = 0f
    private var bankAngle = 0f
    private var rollSpeed = 0f
    private var nose = 0f
    private var intentSmooth = 0f

    /**
     * Weighty inertial roll with bounded angular acceleration and turn rate.
     * Scripted axial barrel rolls are added afterwards so they never steer the animal.
     */
    private fun integrateRoll(target: Float, dt: Float) {
        if (dt <= 0f) {
            bankAngle = target
            rollSpeed = 0f
            nose = target
            return
        }
        val acc = (12.0f * (target - bankAngle) - 6.6f * rollSpeed).coerceIn(-MAX_ROLL_ACC, MAX_ROLL_ACC)
        rollSpeed = (rollSpeed + acc * dt).coerceIn(-MAX_ROLL_RATE, MAX_ROLL_RATE)
        bankAngle = (bankAngle + rollSpeed * dt).coerceIn(-.88f, .88f)
        nose += (bankAngle - nose) * (1f - exp(-2.6f * dt))
    }

    fun idle() {
        val t = g.phaseTime
        val dock = g.phase == TITLE
        g.turnIntent = 0f
        g.courseTurn = 0f
        g.courseHeading = 0f
        g.speed = 0f
        g.dive = 0f
        g.dawn = if (dock) 0f else 1f
        g.flap = if (dock) 0f else .44f
        g.storm = if (g.phase == LOST) .7f else 0f
        val d = g.dragon
        if (dock) {
            d.place(dockX(0f),dockY(0f),dockZ(0f))
            d.size = DOCK_SIZE
            d.yaw = dockYaw(0f)
            d.pitch = 0f
            d.roll = 0f
        } else {
            d.place(1.82f + .068f * sin(t * .31f), -1.044f + .066f * sin(t), -4.37f)
            d.size = 2.62f
            d.yaw = .63f + .13f * cos(t * .3f)
            d.pitch = .04f * cos(t * .7f)
            d.roll = .1f * sin(t)
            // Keep the report on the left and the wet eye on the right.
            // The rider still has the same wingspan after the last shot.
            val w = g.actor(WHALE, 0, GameKun.LENGTH, 0f)
            val range = (if (g.phase == WON) 25.6f else 41.4f) + 1.52f * cos(.26f*t)
            GameKun.broadside(w,range*(.367f+.056f*sin(.187f*t)),
                range*(.159f+.032f*cos(.46f*t)),range,.082f+.019f*cos(.23f*t))
        }
    }

    fun fly(dt: Float) {
        val t = g.time
        if (dt == 0f) {
            courseTurnVel = 0f
            beamBlend = 0f
            evadeCmdX = 0f
            evadePosX = 0f
            evadeVelX = 0f
            evadeRoll = 0f
            evadeRollVel = 0f
            leadX = 0f
            leadVelX = 0f
            intentSmooth = 0f
            g.courseTurn = 0f
            g.courseHeading = 0f
        }
        val deck = t < 24f
        val leap = ramp(t, 24f, 27f)
        val opening = pulse(t, 24.8f, 28f, 32.5f, 37.6f)
        val plunge = pulse(t, 157f, 160.5f, 165f, 170f)
        val hull = pulse(t, 405f, 409f, 412f, 417f)
        val spout = pulse(t, 532f, 542f, 548f, 556f)
        val reprise = pulse(t, 818f, 821f, 824f, 832f)
        g.storm = pulse(t, 148f, 163f, 539f, 553f) +
            pulse(t, 845f, 854f, 900f, 912f) + pulse(t, 923f, 930f, 945f, 955f)
        val descent = pulse(t, 1005f, 1010f, 1013f, 1018f) + pulse(t, 1196f, 1200f, 1203f, 1208f) +
            pulse(t, 1308f, 1312f, 1316f, 1320f) + pulse(t, 1543f, 1546f, 1550f, 1554f) +
            pulse(t, 1619f, 1624f, 1627f, 1631f)
        val ascent = pulse(t, 1576f, 1580f, 1583f, 1588f) + pulse(t, 1766f, 1774f, 1781f, 1788f) +
            pulse(t, 1867f, 1876f, 1881f, 1889f) + pulse(t, 2061f, 2072f, 2081f, 2089f)
        g.dawn = if (t < 997f) ramp(t, 32f, 42f) - pulse(t, 806f, 815f, 825f, 836f)
        else 1f - ramp(t, 997f, 1005f) + .15f * ramp(t, 1195f, 1205f) +
            .50f * ramp(t, 1540f, 1556f) + .25f * ramp(t, 1760f, 1778f) - .90f * ramp(t, 2024f, 2060f)
        g.dive = opening + plunge + hull + reprise + descent
        val cruise = .5f + .33f * sin(t * .83f) + .17f * sin(t * .27f)
        g.speed = if (deck) 0f else leap * (10f + cruise * 5f + 15f * g.dive + 9f * spout + 11f * ascent)

        val drift = .024f * sin(.52f * t) + .016f * cos(.29f * t)
        val slalom = pulse(t, 1032f, 1044f, 1084f, 1094f) + pulse(t, 1315f, 1325f, 1412f, 1423f) +
            pulse(t, 1434f, 1446f, 1496f, 1508f) + pulse(t, 1570f, 1580f, 1644f, 1655f)
        val zoom = g.eyePass
        val reunion = pulse(t, 734f, 744f, 777f, 781f) + pulse(t, 970f, 982f, 1001f, 1006f) +
            .327f * ramp(t, 2078f, 2093f)
        val farewell = pulse(t, 741f, 752f, 778f, 781f) + pulse(t, 978f, 987f, 1000f, 1005f) +
            .113f * ramp(t, 2085f, 2099f)
        // At the end of the escort let the rider climb against open sky.
        // When the whale turns its shoulder towards us he arcs back into
        // view before disappearing above the cloud deck.
        val depart = pulse(t, 735f, 748f, 776f, 780f) + pulse(t, 971f, 986f, 998f, 1004f)
        val arc = pulse(t, 748f, 755f, 758f, 767f) + pulse(t, 984f, 991f, 993f, 1000f)
        val star = ramp(t, 2028f, 2034f)
        val panorama = GameKun.wide(t) * (1f - reunion) * (1f - zoom)
        val approach = GameKun.approach(t)
        val turnAway = sin(approach * 3.1415927f)
        val look = (1f - .91f * zoom) * (1f - .47f * panorama)
        val d = g.dragon
        val push = ramp(t, 0f, 14f)
        // Across the harbour, the same mooring and two light sources remain
        // underneath the mount. The reveal moves the dock, never the HMD.
        val watch = g.harbourPass
        val pan = if (watch) ramp(t, 14f, 24f) - .5f else 0f
        val px = if (watch) 2.936f + .145f*pan else dockX(push)
        val py = if (watch) -1.53f - .15f*pan else dockY(push)
        val pz = if (watch) -6.85f + .72f*pan else dockZ(push)
        val mooring = if (watch) 1.22f - .11f*pan else dockYaw(push)
        val diveZ = 1.22f * opening + .64f * plunge + .38f * hull + .64f * descent + .45f * ascent
        // No change in the viewer's field of view. The mount recedes into
        // the convoy, then sweeps back into a three-quarter view at the eye.
        val z = -3.2f - (2.76f - 1.55f * turnAway) * zoom - 4.29f * panorama -
            diveZ + .08f * sin(t * .72f) - 10.3f * reunion - (14.9f - 5.46f * depart - 7.03f * arc) * farewell
        val eyeLane = -z * (.402f - .123f * approach + .022f * sin(.73f * t))
        val eyeHeight = -z * (-.206f + .042f * turnAway + .015f * cos(.62f * t))
        // Cross the dark throat grooves before the sun catches the
        // pectoral fin. The tip of the fin and the signalling glint need
        // separate screen space, especially when turning above the clouds.
        val jaw = pulse(t, 569f, 579f, 586f, 594f) + pulse(t, 607f, 612f, 616f, 621f)
        val lane = pulse(t, 538f, 541f, 544f, 546f) + pulse(t, 1756f, 1759f, 1763f, 1766f)
        val midLane = -z * (.072f + .106f * sin(.196f * (t - 575f)) - .236f * jaw - .212f * lane +
            .063f * star * cos(.119f*t))
        // Before the rescued calf sings, break to port. Lateral separation
        // keeps the two wings clear of the response light as it rises.
        val aside = pulse(t, 1186f, 1190.2f, 1192.1f, 1196f) +
            .79f * pulse(t, 1756f, 1760.15f, 1762.5f, 1766f)
        val high = .38f * pulse(t, 24f, 25.6f, 26f, 28f) + .24f * spout + .23f * ascent
        val carve = (.23f - .45f * approach + .116f * sin(.78f * t)) * zoom +
            .24f * jaw * cos(.52f * t) + depart * (.23f - .43f * arc) +
            .19f * aside * cos(.85f * (t - if (t < 1500f) 1188f else 1758f))

        // Pure authored automatic cinematic flight course (+1 = RIGHT curve, -1 = LEFT curve).
        // Never reads aimX/aimY or manual flight steering.
        val canyonTurn = .64f * pulse(t, 65f, 68f, 71.5f, 74.5f) -
            .74f * pulse(t, 76f, 79f, 82.5f, 85.5f) +
            .86f * pulse(t, 87.5f, 90.2f, 93.4f, 95.6f)
        val act1Turn = pulse(t, 42f, 47f, 65f, 68f) * .42f * sin((t - 44f) * .28f) +
            canyonTurn +
            pulse(t, 106f, 112f, 478f, 483f) * (.44f + .14f * g.storm) * sin(t * .25f) +
            pulse(t, 502f, 510f, 528f, 535f) * .32f * sin(t * .24f) +
            pulse(t, 782f, 788f, 958f, 964f) * (.48f + .12f * g.storm) * sin(t * .27f)
        val act2Turn = slalom * .62f * sin(t * .30f) +
            pulse(t, 1005f, 1015f, 2018f, 2028f) * (1f - slalom) * .36f * sin(t * .23f)
        val rawCourse = (act1Turn + act2Turn).coerceIn(-1f, 1f)

        val evadeSide = g.lastEvadeSide
        val targetEvadeRoll: Float
        if (dt > 0f) {
            beamBlend += ((if (evadeSide != 0f) 1f else 0f) - beamBlend) * (1f - exp(-3.5f * dt))
            val evadeGoalX = evadeSide * 1.18f
            evadeCmdX += (evadeGoalX - evadeCmdX) * (1f - exp(-3.6f * dt))
            val eErr = evadeCmdX - evadePosX
            targetEvadeRoll = (-(.68f * eErr - .32f * evadeVelX) - .06f * evadeSide).coerceIn(-.58f, .58f)
            val erAcc = (12.0f * (targetEvadeRoll - evadeRoll) - 6.6f * evadeRollVel)
                .coerceIn(-MAX_ROLL_ACC, MAX_ROLL_ACC)
            evadeRollVel = (evadeRollVel + erAcc * dt).coerceIn(-MAX_ROLL_RATE, MAX_ROLL_RATE)
            evadeRoll = (evadeRoll + evadeRollVel * dt).coerceIn(-.70f, .70f)
            val eLatAcc = (-7.4f * sin(evadeRoll) - 2.45f * evadeVelX + .74f * eErr)
                .coerceIn(-MAX_LAT_ACC, MAX_LAT_ACC)
            evadeVelX = (evadeVelX + eLatAcc * dt).coerceIn(-MAX_LAT_VEL, MAX_LAT_VEL)
            evadePosX = (evadePosX + evadeVelX * dt).coerceIn(-1.50f, 1.50f)
        } else {
            targetEvadeRoll = 0f
        }

        val free = ramp(t, 36f, 43f) * (1f - zoom) * (1f - reunion) * (1f - farewell) *
            (1f - depart) * (1f - aside) * (1f - .55f * panorama) * (1f - .85f * g.dive) * (1f - beamBlend)
        val courseTarget = (rawCourse * free).coerceIn(-1f, 1f)
        if (dt > 0f) {
            val ctAcc = (5.0f * (courseTarget - g.courseTurn) - 4.4f * courseTurnVel).coerceIn(-1.4f, 1.4f)
            courseTurnVel = (courseTurnVel + ctAcc * dt).coerceIn(-.85f, .85f)
            g.courseTurn = (g.courseTurn + courseTurnVel * dt).coerceIn(-1f, 1f)
            // Integrate gentle sky heading only while turning (zero drift on straight legs).
            // Positive yaw rotates sky -Z toward -X (screen LEFT), matching a RIGHT turn (+courseTurn).
            val room = (1f - (g.courseHeading / .55f).let { it * it }).coerceIn(0f, 1f)
            val hRate = if (g.courseTurn * g.courseHeading > 0f) .095f * room else .095f
            g.courseHeading = (g.courseHeading + hRate * g.courseTurn * dt).coerceIn(-.52f, .52f)
        } else {
            g.courseTurn = courseTarget
            courseTurnVel = 0f
            g.courseHeading = 0f
        }

        // Right turn (+courseTurn) -> right wing down (-roll), nose right (-yaw), dragon framed
        // off-center LEFT (-leadX) opening ~65% lead room toward the curving canyon on the right.
        val targetBank = ((-.47f * g.courseTurn + targetEvadeRoll + drift * free) * (1f - .78f * zoom) + carve)
            .coerceIn(-.85f, .85f)
        integrateRoll(targetBank, dt)
        val leadGoalX = -1.12f * g.courseTurn * (1f - .78f * zoom)
        if (dt > 0f) {
            val leadAcc = (6.5f * (leadGoalX - leadX) - 5.1f * leadVelX).coerceIn(-3.6f, 3.6f)
            leadVelX = (leadVelX + leadAcc * dt).coerceIn(-1.6f, 1.6f)
            leadX = (leadX + leadVelX * dt).coerceIn(-1.25f, 1.25f)
        } else {
            leadX = leadGoalX
            leadVelX = 0f
        }

        val course = ramp(t, 32f, 44f) * (1f - zoom) * (1f - reunion) * (1f - .81f * g.dive)
        val lateral = sin(bankAngle)
        val load = sqrt(lateral * lateral + .0064f) - .08f
        val belowSight = (.388f + .46f * load) * course
        val soarY = .10f * sin(.37f * t) * free
        val soarPitch = .037f * cos(.37f * t) * free
        // Transfer the push through the feet before the first downstroke.
        // This lives outside the longer glide away from the mooring.
        val jump = .18f * pulse(t, 24f, 24.58f, 24.85f, 25.73f)
        d.place(
            px + leap * (look * (leadX + evadePosX) + eyeLane * zoom + midLane * panorama -
                px - 3.3f * reunion - 5.3f * farewell),
            py + jump + leap * (look * soarY - .45f + high - .39f * g.dive + (eyeHeight + .45f) * zoom -
                (.47f + .41f * jaw) * panorama - belowSight - py +
                2.1f * reunion + 4.1f * farewell - star * (.31f + 1.63f * ramp(t, 2074f, 2093f))),
            pz + leap * (z - pz)
        )
        if (aside > 0f) d.x += (-.432f * -z - d.x) * aside
        if (depart > 0f) {
            val skyline = .367f + .046f * sin(t * .426f)
            d.x += ((.465f + .108f * sin(.3f*t))*z - d.x) * depart
            d.y += (-z*skyline - d.y) * depart
        }
        val chase = 2.62f + .13f * opening + .17f * spout
        d.size = DOCK_SIZE + (chase - DOCK_SIZE) * leap
        // Turn intent follows the inertial bank & authored course curve, never target-lock aim.
        val rawIntent = (1.28f * bankAngle + .26f * targetBank).coerceIn(-1f, 1f)
        if (dt <= 0f) intentSmooth = rawIntent
        else intentSmooth += (rawIntent - intentSmooth) * (1f - exp(-5.2f * dt))
        g.turnIntent = leap * intentSmooth
        d.yaw = mooring * (1f - leap) + leap *
            (-.055f * evadeVelX + .24f * bankAngle + .28f * nose +
                zoom * (.54f + .23f * turnAway) + panorama * (.117f - .211f * jaw))
        d.pitch = leap * (soarPitch * (1f - .73f * zoom) + zoom * (.038f + .089f * cos(approach * 3.1415927f)) -
            .94f * opening - .43f * plunge - .24f * hull +
            .55f * spout + .34f * pulse(t, 33f, 36f, 37f, 42f) + .79f * high +
            .39f * ascent - .58f * descent + depart*(.143f - .186f*arc))
        val roll = ramp(t, 27.8f, 32.9f) + ramp(t, 820.4f, 824f) - ramp(t, 1008f, 1013.7f) +
            ramp(t, 1310f, 1315f) - ramp(t, 1544f, 1549f) + ramp(t, 1873f, 1879f)
        d.roll = leap * bankAngle + (2.0 * PI).toFloat() * roll
        val carveGlide = 1f - .42f * ramp(abs(bankAngle), .24f, .62f) * (1f - max(0f, d.pitch).coerceIn(0f, 1f))
        g.flap = if (t < 23f) 0f else ((.16f + .56f * cruise + .62f * max(0f, d.pitch) +
            .14f * abs(rollSpeed) + (1f - leap)) * carveGlide).coerceIn(0f, 1f) * (1f - g.dive * .85f)

        val wake = max(g.dive, abs(bankAngle) * .85f + abs(evadeVelX) * .22f)
        if (leap > .6f && wake > .27f && reunion < .1f) {
            for (i in 0..1) {
                val w = g.actor(WAKE, i, .024f * wake, dt)
                w.attach(d, if (i == 0) -.92f else .92f, .07f, .05f)
                w.x2 = w.x + bankAngle * .52f
                w.y2 = w.y - d.pitch * .6f
                w.z2 = min(-1.55f, w.z + 1.45f * wake)
                w.trail = ramp(wake, .27f, .78f)
            }
        }
    }
}
