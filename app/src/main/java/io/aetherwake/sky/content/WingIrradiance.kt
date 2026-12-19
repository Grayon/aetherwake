package io.aetherwake.sky.content

import kotlin.math.*

/** Directional transmission averaged over the actual moving arm and finger bays.
 * The PBR shader still supplies the front reflection. Only bare membrane texels
 * receive this extra transmitted light (see the sail mask in finishes.py).
 * Positions are in the shoulder frame, directions point toward the light. */
internal class WingIrradiance {
    val source = SilkLighting.Ray()
    val observer = SilkLighting.Ray()
    val local = SilkLighting.Frame()

    fun transmitted(pose: FlightPose, side: Float): Float {
        val joints = pose.joints
        var energy = 0f
        var area = 0f
        val sx = source.x
        val sy = source.y
        val sz = source.z
        val ox = observer.x - .058f * side
        val oy = observer.y + .026f
        val oz = observer.z + .015f
        for (i in 2..14) {
            val a = joints[i-1]
            val b = joints[i]
            val ex = b.x-a.x
            val ey = b.y-a.y
            val ez = b.z-a.z
            val q = joints[i+14]
            // The membrane follows the rotated +Z chord, including washout.
            val cx = 2f*(q.qx*q.qz+q.qw*q.qy)
            val cy = 2f*(q.qy*q.qz-q.qw*q.qx)
            val cz = 1f-2f*(q.qx*q.qx+q.qy*q.qy)
            val nx = cy*ez-cz*ey
            val ny = cz*ex-cx*ez
            val nz = cx*ey-cy*ex
            val projected = sqrt(nx*nx+ny*ny+nz*nz)
            val inv = 1f/max(1e-6f,projected)
            val chord = .35f-.30f*smoothStep(.30f,.98f,abs(b.bx))
            val vx = ox-.5f*(a.x+b.x+chord*cx)
            val vy = oy-.5f*(a.y+b.y+chord*cy)
            val vz = oz-.5f*(a.z+b.z+chord*cz)
            val v = 1f/sqrt(vx*vx+vy*vy+vz*vz+1e-8f)
            val ldot = (nx*sx+ny*sy+nz*sz)*inv
            val vdot = (nx*vx+ny*vy+nz*vz)*v*inv
            // Both sides transmit. Keep the onset smooth at grazing angles,
            // especially as the wrist turns during the recovery stroke.
            val back = smoothStep(-.014f,.109f,-ldot*vdot)
            val forward = smoothStep(.23f,.96f,-(sx*vx+sy*vy+sz*vz)*v)
            val through = sqrt(abs(ldot))*(.10f+.61f*back+.29f*forward)
            val weight = chord*projected*q.sz
            energy += weight*through
            area += weight
        }
        return (energy/max(area,1e-6f)).coerceIn(0f,1f)
    }
}
