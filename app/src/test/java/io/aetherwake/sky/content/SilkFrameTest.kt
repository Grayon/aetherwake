package io.aetherwake.sky.content

import org.junit.Assert.*
import org.junit.Test

class SilkFrameTest {
    private val cloth = Silk()
    private val frame = SilkFrame()
    private val upload = MeshUpload { _, _ -> }
    private var writes = 0

    private fun advance(dt: Float) = cloth.advance(dt, .1f, .2f, .4f, .3f, .25f, .8f)

    private fun draw(clock: Float, accept: Boolean = true, storm: Float = .2f, scale: Float = 0f) =
        frame.update(cloth, clock, 1f, .8f, .9f, .7f, storm, .1f, scale, upload) {
            writes++
            accept
        }

    @Test fun onlyPrimingReleaseAndCompletedStepsChangeTheSolverGeneration() {
        val start = cloth.generation
        advance(0f)
        assertEquals(start + 1, cloth.generation)
        advance(Silk.STEP * .5f)
        advance(0f)
        assertEquals(start + 1, cloth.generation)
        advance(Silk.STEP * .5f)
        assertEquals(start + 2, cloth.generation)
        advance(2f * Silk.STEP)
        assertEquals(start + 4, cloth.generation)
        cloth.release()
        assertEquals(start + 5, cloth.generation)
        advance(0f)
        assertEquals(start + 6, cloth.generation)
    }

    @Test fun geometryIsKeyedBySolverIdentityGenerationAndRawMotionClock() {
        advance(0f)
        val surface = SilkSurface()
        assertEquals(1069, surface.x.size)
        assertTrue(surface.geometry(cloth, 0f))
        assertFalse(surface.geometry(cloth, 0f))
        assertTrue(surface.geometry(cloth, -0f))
        assertFalse(surface.geometry(cloth, -0f))
        val before = surface.x.copyOf()
        assertTrue(surface.geometry(cloth, .5f))
        assertFalse(before.contentEquals(surface.x))
        advance(Silk.STEP)
        assertTrue(surface.geometry(cloth, .5f))
        val other = Silk().apply { advance(Silk.STEP, 0f, 0f, 1f, 0f, 0f, 0f) }
        assertEquals(cloth.generation, other.generation)
        assertTrue(surface.geometry(other, .5f))
        surface.update(other, .5f, .7f)
        assertTrue(surface.geometry(other, .5f))
    }

    @Test fun stationaryGeometrySkipsUploadsButMovingEyesAndLightingStillShade() {
        advance(0f)
        repeat(5) { assertTrue(draw(0f)) }
        assertEquals(1, writes)
        val xyz = frame.surface.x.copyOf()
        val red = frame.surface.red.copyOf()
        frame.light.eye.set(.25f, .5f, 1f)
        assertTrue(draw(0f))
        assertFalse(red.contentEquals(frame.surface.red))
        assertArrayEquals(xyz, frame.surface.x, 0f)
        assertTrue(draw(0f, storm = .3f))
        assertTrue(draw(0f, storm = .3f, scale = .92f))
        frame.light.rail.set(.5f, .2f, .1f)
        assertTrue(draw(0f, storm = .3f, scale = .92f))
        assertEquals(5, writes)
        repeat(2) { draw(-0f, storm = .3f, scale = .92f) }
        assertEquals(6, writes)
        advance(Silk.STEP)
        draw(-0f, storm = .3f, scale = .92f)
        assertEquals(7, writes)
        frame.invalidate()
        draw(-0f, storm = .3f, scale = .92f)
        assertEquals(8, writes)
    }

    @Test fun rejectedGeometryAndLightingRetryWithFreshDataAfterBackoff() {
        advance(0f)
        assertTrue(draw(0f))
        assertFalse(draw(1f, accept = false))
        repeat(2) { assertFalse(draw(1f)) }
        assertEquals(2, writes)
        assertTrue(draw(1f))
        assertEquals(3, writes)
        frame.light.sun.set(0f, 1f, 0f)
        assertFalse(draw(1f, accept = false))
        cloth.release()
        frame.invalidate()
        repeat(2) {
            advance(Silk.STEP)
            assertFalse(draw(2f + it))
        }
        assertFalse(frame.surface.current(cloth, 3f))
        advance(Silk.STEP)
        repeat(2) { assertTrue(draw(4f)) }
        assertEquals(5, writes)
        val reference = SilkSurface().also { it.geometry(cloth, 4f) }
        frame.light.shade(reference, 1f, .8f, .9f, .7f, .2f, .1f, 0f)
        val mesh = frame.surface
        assertArrayEquals(reference.x, mesh.x, 0f)
        assertArrayEquals(reference.y, mesh.y, 0f)
        assertArrayEquals(reference.z, mesh.z, 0f)
        for (i in mesh.x.indices) {
            assertEquals(DynamicSurface.rgba(reference.red[i], reference.green[i], reference.blue[i]),
                DynamicSurface.rgba(mesh.red[i], mesh.green[i], mesh.blue[i]))
        }
    }
}
