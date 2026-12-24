package io.aetherwake.sky.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.StageEnvironmentLightingComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Quat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Incident sky radiance for the PBR materials in the full-immersion Stage.
 * The distant background and local lights can still render on runtimes that
 * cannot prefilter an EXR. Never do any texture IO on a shot boundary. */
internal class SkyIrradiance(private val stage: Entity) {
    private val probes = ArrayList<TextureResource>(SkyPassage.horizons.size)
    private val exponents = floatArrayOf(7.81f, 9.28f, 7.46f, 9.32f, 8.62f, 8.58f, 8.19f, 8.41f, 8.27f)
    private val current = ArrayList<TextureResource>(49)
    val ripples: List<TextureResource> get() = current
    private var environment: StageEnvironmentLightingComponent? = null
    private val orientation = ProbeOrientation()
    private var last = -1
    private var flash = -1
    private var closed = false

    suspend fun prepare() {
        val batch = ArrayList<TextureResource>(SkyPassage.horizons.size)
        try {
            withRollback({ batch.releaseAll { it.close() } }) {
                val begin = System.nanoTime()
                withContext(Dispatchers.IO) {
                    for (name in SkyPassage.horizons) {
                        ensureActive()
                        val options = ImageBasedLightingGenerationOption().apply {
                            desiredCubemapFaceSize = 64L
                            textureEncoding = TextureEncoding.LINEAR
                            sampleQuality = ImageBasedLightingSampleQuality.NORMAL
                        }
                        // Replacing the environment drops the component's reference.
                        // Keep the probe for subsequent chapter visits until close().
                        val probe = TextureResource.load("sky/$name.exr", option = options)
                        batch.add(probe)
                        probe.toGlobal()
                    }
                }
                if (closed) throw CancellationException()
                val component = StageEnvironmentLightingComponent(ImageBasedLightSource.Single(batch.first()), exponents[0])
                stage.components.set(component)
                environment = component
                last = -1
                flash = -1
                orientation.invalidate()
                probes.addAll(batch)
                batch.clear()
                Log.i(FlightWorld.TAG, "Stage sky IBL: ${probes.size} probes in ${(System.nanoTime()-begin)/1000000} ms")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(FlightWorld.TAG, "EXR prefilter unavailable, continuing with direct lights", e)
        }
    }

    // Small cached linear irradiance maps. The dry swatch is also used
    // when the same towers reappear above water on the climb to the sun.
    suspend fun prepareWater() {
        val textures = ArrayList<TextureResource>(49)
        try {
            withRollback({ textures.releaseAll { it.close() } }) {
                withContext(Dispatchers.IO) {
                    for (i in 0..48) {
                        ensureActive()
                        val name = if (i == 48) "dry" else "swell$i"
                        val options = TextureCreateOption().apply { colorSpace = TextureColorSpace.RAW }
                        val texture = TextureResource.load("abyss/tide/$name.png", option = options)
                        textures.add(texture)
                        texture.toGlobal()
                    }
                }
                if (closed) throw CancellationException()
                current.addAll(textures)
                textures.clear()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(FlightWorld.TAG, "Missing irradiance frames, using the base stone finish", e)
        }
    }

    fun update(sky: SkyPassage,heading: Quat) {
        val probe = environment ?: return
        val index = sky.horizon
        val level = (sky.bolt * 16).roundToInt()
        if (index != last) {
            orientation.invalidate()
            probe.source = ImageBasedLightSource.Single(probes[index])
        }
        if (index != last || flash != level) {
            probe.intensityExponent = exponents[index] + .043f * level
            flash = level
            last = index
        }
        val q = sky.orientation
        orientation.write(heading.x, heading.y, heading.z, heading.w, q.x, q.y, q.z, q.w) {
            probe.rotation = heading * q
        }
    }

    /** Called after the owning Stage and all material instances have gone. */
    fun close() {
        closed = true
        environment = null
        orientation.invalidate()
        try {
            closeAll({ probes.releaseAll { it.close() } }, { current.releaseAll { it.close() } })
        } finally {
            probes.clear()
            current.clear()
        }
    }
}
