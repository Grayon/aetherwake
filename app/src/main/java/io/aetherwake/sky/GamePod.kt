package io.aetherwake.sky

import kotlin.math.*

/**
 * Place the whale calves in lanes measured in metres. The *whole* pod
 * drifts across the flight path to bring the singer within reach. Keeping
 * the intervals in world space means that a calf turning into the light
 * can't exchange places with its neighbour as it approaches the rider.
 */
internal object GamePod {
    fun river(t: Float): Float {
        val verse = (t/13f).toInt()
        var shift = 0f
        for (i in max(1, verse-1)..min(9, verse+1)) {
            val w = pulse(t-13f*i, -2f, 3.7f, 10f, 15f)
            shift += (3-i%5)*9.15f*w
        }
        return shift + 2.72f*sin(.167f*t) + .92f*sin(.267f*t)
    }

    fun migration(calf: GameObject, s: Float, signal: Float, flock: Float, swing: Float, vx: Float) {
        val i = calf.slot-1
        val entry = 11f+i*3.35f
        val lane = i-3
        val tier = if (i%2==0) 1f else -1f
        val flight = s*(.251f+.011f*i)+2.38f*i
        val first = 1f-ramp(s,entry,entry+6.36f)
        val close = 1f-ramp(s,20f,40f)
        val fin = pulse(s,68f,84f,114f,128f)
        val rise = ramp(s,132f,163f)
        val spread = 12.63f+1.21f*ramp(s,107f,120f)+1.08f*flock+1.83f*rise
        val x = lane*spread+swing+1.01f*sin(.71f*flight)-first*1.86f
        val z = 53.6f - 10.8f*close - 8.2f*fin + 5.15f*tier +
            3.52f*cos(.59f*flight) + 3.7f*flock - 6.31f*signal + rise*1.5f
        // Headroom for the rider underneath and the far wing overhead.
        // A new calf first rises from below the camera into its own lane.
        val wave = (4.37f+1.74f*rise)*cos(.73f*flight)
        val y = 3.43f+4.65f*tier+wave-2.78f*fin+4.31f*rise
        val callY = 5.04f+1.85f*cos(flight)
        calf.size *= .15f+.85f*ramp(s,entry,entry+2.6f)
        calf.place(x, y+(callY-y)*signal-first*(z*1.12f+9.5f), -z)
        calf.yaw = -.031f*vx+.126f*sin(flight)+.041f*lane
        calf.pitch = .13f*cos(flight)+.48f*first-.071f*fin+.12f*rise
        calf.roll = .186f*sin(.7f*flight)-.018f*vx
    }

    // The five voices pass from port to starboard in an unbroken arc.
    // The larger, silent calves can enter behind the first singer without
    // diving through the adult's near shoulder.
    fun meridian(s: Float): Float {
        val arc = 31.5f-41.16f*ramp(s,6f,46.5f)
        return arc*(1f-ramp(s,46.5f,60f))+2.5f*sin(.168f*s)
    }

    fun home(calf: GameObject, s: Float, lift: Float, rise: Float, far: Float, arc: Float) {
        val i = calf.slot-1
        val lane = i-3.5f
        val tier = if (i%2==0) 1f else -1f
        val phase = .262f*s + 2.45f*i
        val enter = i*2.54f
        val out = if (i==0) 0f else 1f-ramp(s,enter,enter+7.73f)
        val spacing = 13.58f + 1.28f*rise + 3.06f*far
        val x = lane*spacing + arc + 1.35f*sin(phase)
        val edge = ramp(abs(x),27f,43f)
        val sweep = pulse(s,8f,13f,22.7f,26f)
        val wake = 53f + 6.32f*tier + 3.21f*cos(.77f*phase) - 5f*lift
        val depth = wake - (9f + 10f*sweep)*edge + 14.1f*far
        val v = 3.11f+4.62f*tier+4.06f*cos(.87f*phase) - 6.81f*edge +
            7.67f*rise + 3.71f*far
        val y = v+(5.62f+1.25f*cos(phase)-v)*lift
        val bank = .19f*sin(.87f*phase)
        // The oldest calf has almost twice the span of the first one.
        val outer = if (i==7) 2.38f else 0f
        if (i>0) calf.size *= .18f+.82f*ramp(s,enter,enter+3.5f)
        calf.place(x+outer, y-out*(depth*1.11f+11.7f), -depth)
        calf.yaw = .056f*lane + .106f*cos(phase)+.08f*pulse(s,6f,20f,37f,52f)
        calf.pitch = .254f*pulse(s,34f,42f,52f,61f)+.087f*sin(phase)+.41f*out
        calf.roll = bank-.052f*rise

        // Carry the lead calf across the actual boundary with the solar battle.
        if (i==0 && s<6f) {
            val join = ramp(s,0f,6f)
            calf.place(-69f+(x+69f)*join,-45f+(y+45f)*join,-120f+(120f-depth)*join)
            calf.yaw = .89f+(calf.yaw-.89f)*join
            calf.pitch *= join
            calf.roll *= join
        }
    }
}
