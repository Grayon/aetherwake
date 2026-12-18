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
        fun dockX(push:Float)=.339f-.109f*push
        fun dockY(push:Float)=.257f-.229f*push
        fun dockZ(push:Float)=-2.192f+.121f*push
        fun dockYaw(push:Float)=1.58f-.701f*push
    }

    private var x = 0f
    private var y = 0f
    private var carryX = 0f
    private var carryY = 0f
    private var turn = 0f
    private var climb = 0f
    private var bankAngle = 0f
    private var rollSpeed = 0f
    private var nose = 0f

    /** Let angular momentum carry the body through a steering reversal.
     * Integrate a damped spring analytically, including the initial velocity.
     * Scripted axial spins are added afterwards so they never steer the animal.
     */
    private fun steer(target: Float, dt: Float) {
        if (dt <= 0f) {
            bankAngle = target
            rollSpeed = 0f
            nose = target
            return
        }
        val decay = exp(-7.7f * dt)
        val a = bankAngle - target
        val b = (rollSpeed + 7.7f * a) / 6.4f
        val c = cos(6.4f * dt)
        val s = sin(6.4f * dt)
        val offset = (a * c + b * s) * decay
        bankAngle = target + offset
        rollSpeed = 6.4f * (b * c - a * s) * decay - 7.7f * offset
        nose += (bankAngle - nose) * (1f - exp(-dt * 5.7f))
    }

    fun idle() {
        val t = g.phaseTime
        val dock = g.phase == TITLE
        g.turnIntent = 0f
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
            x = 0f
            y = 0f
            carryX = 0f
            carryY = 0f
            turn = 0f
            climb = 0f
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

        val k = 1f - exp(-6.4f * dt)
        val dx = 1.39f * g.aimX - x
        val dy = .82f * g.aimY - y
        x += k * dx
        y += k * dy
        // The aiming point is independent. Carry momentum through a reversal
        // instead of translating the entire saddle the instant the aim changes.
        val response = 1f - exp(-12.7f * dt)
        carryX += response * (x - carryX)
        carryY += response * (y - carryY)
        turn += ((-.62f * dx - .17f * g.aimX).coerceIn(-.73f, .73f) - turn) * k
        climb += ((.39f * dy + .11f * g.aimY).coerceIn(-.4f, .4f) - climb) * k
        val drift = .08f * sin(.92f * t) + .04f * cos(.43f * t)
        val canyon = pulse(t, 67f, 71f, 95f, 98f)
        val slalom = pulse(t, 1032f, 1044f, 1084f, 1094f) + pulse(t, 1315f, 1325f, 1412f, 1423f) +
            pulse(t, 1434f, 1446f, 1496f, 1508f) + pulse(t, 1570f, 1580f, 1644f, 1655f)
        val bank = canyon * .54f * sin(t * 1.1f) + .31f * sin(.9f * t) * g.storm +
            slalom * .37f * sin(t * .61f) + .31f * sin(.53f * t) * ascent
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
        val curve = ((turn + bank + drift) * (1f - .78f * zoom) + carve).coerceIn(-.95f, .95f)
        steer(curve, dt)
        // Roll leads the path into the bend. The lift vector tilts inward,
        // dropping the keel, then the animal gains that height back as it levels.
        // Blend both offsets out for close-ups, rolls and dives.
        val course = ramp(t, 32f, 44f) * (1f - zoom) * (1f - reunion) * (1f - .81f * g.dive)
        val lateral = sin(bankAngle)
        val load = sqrt(lateral * lateral + .0064f) - .08f
        val inward = (.32f * lateral + .43f * sin(nose)) * (1f - .19f * carryX * carryX)
        val belowSight = (.388f + .48f * load) * course
        // Transfer the push through the feet before the first downstroke.
        // This lives outside the longer glide away from the mooring.
        val jump = .18f * pulse(t, 24f, 24.58f, 24.85f, 25.73f)
        d.place(
            px + leap * (look * carryX + drift * 1.1f + bank * .24f - course * inward + eyeLane * zoom + midLane * panorama -
                px - 3.3f * reunion - 5.3f * farewell),
            py + jump + leap * (look * carryY - .45f + drift * .43f + high - .39f * g.dive + (eyeHeight + .45f) * zoom -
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
        // The eyes and arms anticipate the turn. The keel and then the tail
        // follow the arc. Never feed these rotations back to the view.
        g.turnIntent = leap * (1.41f * curve + .29f * (curve - bankAngle) -
            .31f * g.aimX).coerceIn(-1f, 1f)
        d.yaw = mooring * (1f - leap) + leap *
            (-.109f * (x / 1.39f) + .235f * bankAngle + .19f * nose +
                .042f * rollSpeed + zoom * (.54f + .23f * turnAway) + panorama * (.117f - .211f * jaw))
        d.pitch = leap * (climb * (1f - .73f * zoom) + zoom * (.038f + .089f * cos(approach * 3.1415927f)) -
            .94f * opening - .43f * plunge - .24f * hull +
            .55f * spout + .34f * pulse(t, 33f, 36f, 37f, 42f) + .79f * high +
            .39f * ascent - .58f * descent + depart*(.143f - .186f*arc))
        val roll = ramp(t, 27.8f, 32.9f) + ramp(t, 820.4f, 824f) - ramp(t, 1008f, 1013.7f) +
            ramp(t, 1310f, 1315f) - ramp(t, 1544f, 1549f) + ramp(t, 1873f, 1879f)
        d.roll = leap * bankAngle + (2.0 * PI).toFloat() * roll
        g.flap = if (t < 23f) 0f else (.16f + .62f * cruise + .6f * max(0f, d.pitch) +
            .29f * abs(turn) + (1f - leap)).coerceIn(0f, 1f) * (1f - g.dive * .85f)

        val wake = max(g.dive, abs(turn) + abs(bank) * .65f)
        if (leap > .6f && wake > .27f && reunion < .1f) {
            for (i in 0..1) {
                val w = g.actor(WAKE, i, .024f * wake, dt)
                w.attach(d, if (i == 0) -.92f else .92f, .07f, .05f)
                w.x2 = w.x + turn * .58f
                w.y2 = w.y - d.pitch * .6f
                w.z2 = min(-1.55f, w.z + 1.45f * wake)
                w.trail = ramp(wake, .27f, .78f)
            }
        }
    }
}
