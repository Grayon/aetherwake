package io.aetherwake.sky.content

/** The CPU geometry and the last accepted vertex stream have different lifetimes.
 * Compare all local lighting inputs, including the translated eye, before skipping
 * a submission. UVs, weave and material are fixed for the lifetime of the mesh. */
internal class SilkFrame {
    val surface = SilkSurface()
    val light = SilkLighting()
    private val inputs = IntArray(22)
    private val accepted = IntArray(inputs.size)
    private var clean = false

    fun invalidate() {
        clean = false
        surface.invalidate()
    }

    private fun ray(at: Int, v: SilkLighting.Ray) {
        inputs[at] = v.x.toRawBits()
        inputs[at+1] = v.y.toRawBits()
        inputs[at+2] = v.z.toRawBits()
    }

    inline fun update(cloth: Silk, clock: Float, daylight: Float, red: Float, green: Float, blue: Float,
                      storm: Float, eyePass: Float, lampScale: Float, upload: MeshUpload,
                      packAndWrite: () -> Boolean): Boolean {
        ray(0, light.eye)
        ray(3, light.sky)
        ray(6, light.sun)
        ray(9, light.lamp)
        ray(12, light.rail)
        inputs[15] = daylight.toRawBits()
        inputs[16] = red.toRawBits()
        inputs[17] = green.toRawBits()
        inputs[18] = blue.toRawBits()
        inputs[19] = storm.toRawBits()
        inputs[20] = eyePass.toRawBits()
        inputs[21] = lampScale.toRawBits()
        if (clean && surface.current(cloth, clock) && inputs.contentEquals(accepted)) return true

        clean = false
        val written = upload.submit {
            surface.geometry(cloth, clock)
            light.shade(surface, daylight, red, green, blue, storm, eyePass, lampScale)
            packAndWrite()
        }
        if (written) {
            inputs.copyInto(accepted)
            clean = true
        }
        return written
    }
}
