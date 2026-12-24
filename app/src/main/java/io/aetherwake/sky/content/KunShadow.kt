package io.aetherwake.sky.content

import io.aetherwake.sky.GameObject
import kotlin.math.*

/** Fraction of the high, warm light lost when the rider crosses the
 * shadow of the whale. Three continuous lobes follow the skull and trunk.
 * Keep this long-range shadow separate from the 3D self-shadow of the rig.
 */
internal class KunShadow {
    private val basis = HullFires.Basis()
    private var x = 0f
    private var y = 0f
    private var z = 0f
    private var dx = 0f
    private var dy = 0f
    private var dz = 0f

    fun amount(w: GameObject, rider: GameObject, lx: Float, ly: Float, lz: Float): Float {
        if (w.size < 1f || w.slot != 0) return 0f
        val k = 2f / w.size
        val a = (rider.x - w.x) * k
        val b = (rider.y - w.y) * k
        val c = (rider.z - w.z) * k
        basis.set(w)
        with(basis) {
            x = a*nx + b*ny + c*nz
            y = a*ux + b*uy + c*uz
            z = a*wx + b*wy + c*wz
            dx = lx*nx + ly*ny + lz*nz
            dy = lx*ux + ly*uy + lz*uz
            dz = lx*wx + ly*wy + lz*wz
        }
        return maxOf(lobe(-.054f,-.626f,.178f,.124f,.335f),
            lobe(-.099f,-.322f,.226f,.181f,.521f),
            lobe(-.083f,.061f,.193f,.168f,.461f))
    }

    private fun lobe(cy: Float, cz: Float, rx: Float, ry: Float, rz: Float): Float {
        val ox = x/rx
        val oy = (y-cy)/ry
        val oz = (z-cz)/rz
        val vx = dx/rx
        val vy = dy/ry
        val vz = dz/rz
        val d = -(ox*vx + oy*vy + oz*vz) / max(1e-6f, vx*vx + vy*vy + vz*vz)
        if (d <= 0f) return 0f
        val u = ox + d*vx
        val v = oy + d*vy
        val w = oz + d*vz
        val edge = .079f + .154f * min(d, 2.5f)
        return smoothStep(1f + edge, 1f - edge, sqrt(u*u + v*v + w*w))
    }
}
