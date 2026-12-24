package io.aetherwake.sky.content

import io.aetherwake.sky.GameObject
import kotlin.math.*
import kotlin.random.Random

/** Short strands of water illuminated in the two plumes. The droplets are
 * evaluated in closed form, so returning from a checkpoint never needs to
 * rebuild a particle history. Velocities include air drag, gravity and a
 * slipstream towards the flukes. Distances and velocities use flight metres.
 */
internal class KunSpray {
    companion object {
        const val COUNT = 196
        // Centres of the two slots on the crown, in leviathan.py coordinates.
        const val LATERAL = .046f
        const val HEIGHT = .061f
        const val LONGITUDINAL = -.598f
        const val STAGGER = .081f
    }
    val basis = HullFires.Basis()
    private val jet = FloatArray(COUNT * 8)
    private var headX = 0f
    private var headY = 0f
    private var headZ = 0f
    private var span = 0f
    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    var vx = 0f; private set
    var vy = 0f; private set
    var vz = 0f; private set
    var radius = 0f; private set
    var glint = 0f; private set

    init {
        val rng = Random(593)
        for (i in 0 until COUNT) {
            val j = 8*i
            val side = if (i%2 == 0) 1f else -1f
            val emit = 1.45f * rng.nextFloat()
            val angle = 2.39996f*i + .52f*rng.nextFloat()
            val fan = 3.4f + 11.4f*rng.nextFloat()
            jet[j] = emit + if (side < 0) STAGGER else 0f
            jet[j+1] = 2.34f + .92f*rng.nextFloat()
            jet[j+2] = .072f + .154f*rng.nextFloat()
            jet[j+3] = .87f*rng.nextFloat() + .25f
            jet[j+4] = side*10.8f + fan*sin(angle)
            jet[j+5] = 43.7f + 20.6f*rng.nextFloat() - 8.6f*emit
            jet[j+6] = 3.31f + fan*cos(angle)
            jet[j+7] = 4.26f*(rng.nextFloat()-.5f)
        }
    }

    fun set(w: GameObject) {
        basis.set(w)
        val r = .5f*w.size
        span = r*LATERAL
        with(basis) {
            headX = w.x + r*(ux*HEIGHT + wx*LONGITUDINAL)
            headY = w.y + r*(uy*HEIGHT + wy*LONGITUDINAL)
            headZ = w.z + r*(uz*HEIGHT + wz*LONGITUDINAL)
        }
    }

    fun sample(i: Int, age: Float): Boolean {
        val j = 8*i
        val t = age - jet[j]
        val life = jet[j+1]
        if (t <= 0f || t >= life) return false
        val drag = .77f
        val v = exp(-drag*t)
        val s = (1f-v)/drag
        val offset = if (i%2 == 0) span else -span
        val n = offset + jet[j+4]*s
        val up = jet[j+5]*s
        val aft = jet[j+7] + jet[j+6]*s + 12f*(t-s)
        val g = 9.81f/drag
        val dn = jet[j+4]*v
        val du = jet[j+5]*v
        val dw = jet[j+6]*v + 12f*(1f-v)
        with(basis) {
            x = headX + nx*n + ux*up + wx*aft
            y = headY + ny*n + uy*up + wy*aft - g*(t-s)
            z = headZ + nz*n + uz*up + wz*aft
            vx = nx*dn + ux*du + wx*dw
            vy = ny*dn + uy*du + wy*dw - g*(1f-v)
            vz = nz*dn + uz*du + wz*dw
        }
        radius = jet[j+2]*(1f-.31f*t/life)
        glint = jet[j+3]*smoothStep(0f,.21f,t)*smoothStep(life,life*.58f,t)
        return true
    }
}
