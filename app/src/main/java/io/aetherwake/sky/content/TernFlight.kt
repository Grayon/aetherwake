package io.aetherwake.sky.content

import kotlin.math.*

/** A single flat skeleton shared by seven terns. All transforms are absolute
 * in Keel00's frame, so a seek or a long glide accumulates no integration error. */
internal object TernFlight {
    const val JOINTS = 64

    fun pose(joints: Array<Joint>, time: Float, gust: Float = 0f) {
        require(joints.size == JOINTS)
        val wind = gust.coerceIn(0f, 1f)
        for (bird in 0 until 7) {
            val body = 1 + 9 * bird
            val root = joints[body]
            val bias = bird * 2.39996f
            // One rising packet of air reaches each bird at a slightly different time.
            val lift = sin(1.19f * time - .40f * root.bx + .16f * root.bz)
            val yaw = .061f * sin(.84f * time + bias) + .032f * lift
            val pitch = .069f * lift + .025f * cos(1.44f * time - bias)
            val bank = (.123f + .10f * wind) * cos(1.19f * time - .40f * root.bx) +
                .082f * sin(1.026f * time + bias)
            // Two to five strokes followed by a longer glide, never a synchronised loop.
            val cycle = time * (1.25f + .109f * (bird % 4)) + bias
            val effort = smoothStep(.08f, .79f, sin(cycle) - .21f + .33f * wind +
                .19f * cos(2.36f * cycle + bias))
            val phase = (18.32f + .73f * (bird % 5)) * time + bias + .54f * sin(.64f * cycle)
            val heave = .21f * lift + .116f * cos(1.26f * time + bias) -
                .017f * effort * sin(phase - .45f)
            root.at(root.bx + .123f * sin(.91f * time + bias), root.by + heave,
                root.bz + .183f * sin(.61f * time + bias)).turn(yaw, pitch, bank)
            wing(joints, body + 1, root, -1f, phase, effort, lift, bank, yaw, pitch)
            wing(joints, body + 4, root, 1f, phase, effort, lift, bank, yaw, pitch)
            // The gaze is steadier than the sternum. The fork fans and trims behind it.
            joints[body + 7].fixed(root).turn(yaw + .18f * sin(1.34f * time + bias),
                .41f * pitch - .083f, .28f * bank)
            joints[body + 8].fixed(root).turn(yaw - .33f * bank,
                pitch - .094f * lift + .055f * effort * cos(phase - .78f), .64f * bank).sx =
                .99f + .18f * abs(bank) + .096f * effort
        }
    }

    private fun wing(j: Array<Joint>, k: Int, body: Joint, side: Float, phase: Float,
                     effort: Float, lift: Float, bank: Float, yaw: Float, pitch: Float) {
        // Wrist folds aft on recovery. The distal fan then catches up as it opens.
        val load = 1f + .31f * side * bank
        val beat = effort * load
        val recover = beat * smoothStep(-.13f, .91f, cos(phase - .18f))
        val base = bank + side * (.038f * lift - .024f)
        j[k].fixed(body).turn(yaw - side * .11f * recover,
            pitch - .072f * beat * cos(phase), base + side * .51f * beat * sin(phase))
        j[k+1].fixed(j[k]).turn(yaw - side * .248f * recover,
            pitch - .147f * beat * cos(phase - .23f),
            base + side * (.603f * beat * sin(phase - .37f) - .061f * lift))
        j[k+2].fixed(j[k+1]).turn(yaw - side * (.025f + .412f * recover),
            pitch - .242f * beat * cos(phase - .47f) + .059f * lift,
            base + side * (.712f * beat * sin(phase - .81f) - .19f * recover - .074f * lift))
    }
}
