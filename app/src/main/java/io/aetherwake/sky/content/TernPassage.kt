package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/** Short wind crossings above the flight lane. The birds are scenery and
 * never enter the game object list, lock candidates, hit tests or score. */
internal class TernPassage {
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set
    var yaw = 0f
        private set
    var pitch = 0f
        private set
    var roll = 0f
        private set
    val scale = 1f
    var time = 0f
        private set
    var gust = 0f
        private set

    fun update(g: Game): Boolean {
        val t = g.time
        val shot = when (t) {
            in 14.7f..23.47f -> 0
            in 94.28f..105.92f -> 1
            in 484.04f..489.32f -> 2
            in 580.33f..588.90f -> 3
            in 742.18f..755.46f -> 4
            in 2082.3f..2095.76f -> 5
            else -> return false
        }
        if (g.menu || g.showReport || g.locked || g.danger > 0f || g.beamWarning ||
            g.eyePass > .04f || g.listening) return false
        for (i in g.objects.indices) {
            val o = g.objects[i]
            if (o.age < 0f) continue
            if (o.targetable) return false
            when (o.kind) {
                BOLT, FIREBALL, BURST, BEAM, MISSILE -> return false
                else -> Unit
            }
        }
        when (shot) {
            0 -> cross(t - 14.7f, 8.77f, -1f, 25f, 7f, .279f, .082f, .24f)
            1 -> cross(t - 94.28f, 11.64f, 1f, 14.1f, 7f, .467f, -.077f, .52f)
            2 -> cross(t - 484.04f, 5.28f, -1f, 21f, 5f, .425f, .106f, .94f)
            3 -> cross(t - 580.33f, 8.57f, -1f, 15.7f, 8f, .295f, .124f, .51f)
            4 -> cross(t - 742.18f, 13.28f, 1f, 22f, 11f, .33f, .115f, .27f)
            else -> cross(t - 2082.3f, 13.46f, -1f, 16.8f, 18f, .32f, .056f, .36f)
        }
        return true
    }

    private fun cross(age: Float, duration: Float, dir: Float, depth: Float, travel: Float,
                      altitude: Float, climb: Float, wind: Float) {
        val u = (age / duration).coerceIn(0f, 1f)
        val angle = u * PI.toFloat()
        val crest = sin(angle)
        val d = depth + travel * u
        val bank = sin(2f * angle - .71f)
        x = dir * d * (3.38f * u - 1.69f)
        y = d * (altitude + climb * u + .062f * crest + .023f * bank)
        z = -d
        yaw = -dir * (.315f + .124f * crest)
        pitch = .032f + .088f * cos(angle) + .36f * climb
        roll = dir * (.105f * bank - .092f * crest)
        time = age + depth * .23f
        gust = wind * (.42f + .58f * crest)
    }
}
