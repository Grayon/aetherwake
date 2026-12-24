package io.aetherwake.sky.content

import kotlin.math.*

/** A single optical path from the viewer to the sunlit face of a ridge.
 * Coordinates follow the flight frame, so looking around cannot move a
 * cloud shadow. Reuse the sample immediately for diffuse and in-scatter.
 */
internal class AerialLight {
    var mist = 0f
        private set
    var forward = 0f
        private set
    var exposure = 1f
        private set

    fun sample(x: Float, y: Float, z: Float, diameter: Float,
               lx: Float, ly: Float, lz: Float, time: Float, horizon: Int) {
        val length = sqrt(x*x + y*y + z*z)
        val travel = max(0f, length - .16f*diameter - 8f)
        val towardsSun = (x*lx + y*ly + z*lz) / max(1f, length)
        val low = smoothStep(29f, -22f, y)
        val range = smoothStep(16f, 131f, travel)
        val density = when (horizon) {
            0, 8 -> .0088f
            2 -> .013f
            4 -> .0081f
            7 -> .0066f
            else -> .0077f
        }
        // Shallow layers of haze accumulate lower down. Elevation and
        // scattering angle give separate cues to distance and sun direction.
        mist = 1f - exp(-travel * density * (.70f + .81f*range) * (.67f + .75f*low))
        forward = smoothStep(.69f, .998f, towardsSun)
        // Offset the moving cloud cover by the height of the caster. Broad
        // penumbrae keep the light continuous while a ridge goes by.
        val dx = x - .81f*y*lx + time*2.21f
        val dz = z - .81f*y*lz - time*1.73f
        val sky = .51f + .235f*sin(.063f*dx + .031f*dz) +
            .167f*cos(.109f*dz - .047f*dx) + .092f*sin(.187f*dx + .088f*dz)
        val sunlight = smoothStep(.13f, .82f, sky)
        val split = when (horizon) {
            1, 3 -> .82f + .33f*sunlight
            4, 7 -> .93f + .13f*sunlight
            else -> 1f
        }
        exposure = split*(1f - .83f*mist)
    }
}
