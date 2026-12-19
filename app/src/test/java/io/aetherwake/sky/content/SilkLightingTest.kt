package io.aetherwake.sky.content

import io.aetherwake.sky.content.SilkSurface.Companion.H
import io.aetherwake.sky.content.SilkSurface.Companion.W
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class SilkLightingTest {
    private val mesh=SilkSurface()
    private val light=SilkLighting()
    private val mid=W*H/2

    private fun flat() {
        for(i in 0 until W*H) {
            mesh.x[i]=.0032f*(i%W-W/2)
            mesh.z[i]=.0097f*(i/W-H/2)
        }
        light.eye.set(0f,2f,0f)
        light.sky.set(0f,1f,0f)
        light.sun.set(0f,1f,0f)
    }

    private fun red(lamp:Float=0f):Float {
        light.shade(mesh,1f,1f,1f,1f,0f,0f,lamp)
        return mesh.red[mid]
    }

    @Test fun warpAndWeftDifferAndTheReverseTransmits() {
        flat()
        val front=red()
        val spec=mesh.green[mid]/front
        light.sun.set(0f,-1f,0f)
        val through=red()
        assertTrue(mesh.green[mid]/through<spec)
        light.sun.set(1f,0f,0f)
        val edge=red()
        assertTrue(front>through && through>edge+.1f)
        light.sky.set(0f,.6f,-.8f)
        light.sun.set(.6f,.8f,0f)
        val across=red()
        light.sun.set(0f,.8f,.6f)
        val along=red()
        assertTrue("warp=$along weft=$across",across>along+.018f)
        light.eye.set(1.2f,1.6f,0f)
        val tilted=red()
        assertTrue(abs(tilted-along)>.014f)
        println("Silk R front=$front through=$through edge=$edge across=$across along=$along tilt=$tilted")
    }

    @Test fun foldedShadeAndLampFalloffRespectViewAndMetres() {
        flat()
        light.sun.set(0f,0f,1f)
        val value=red()
        mesh.y[mid-2]=.0025f
        mesh.y[mid+2]=.0025f
        val valley=red()
        assertTrue(valley<.8f*value)
        mesh.y[mid-2]=-.0025f
        mesh.y[mid+2]=-.0025f
        assertEquals(value,red(),.00001f)
        light.lamp.set(0f,.5f,0f)
        light.rail.set(0f,10f,0f)
        val lamp=red(2f)
        assertTrue(lamp>value+.04f)
        light.lamp.set(0f,1f,0f)
        assertEquals(lamp,red(1f),.00001f)
        assertEquals(value,red(3f),.00001f)
        println("Silk R ridge=$value valley=$valley lamp=$lamp")
    }

    @Test fun continuousGrazingLightAndRigidLocalFrame() {
        val frame=SilkLighting.Frame()
        val ray=SilkLighting.Ray()
        val s=sqrt(.5f)
        frame.orient(0f,s,0f,s)
        frame.local(ray,1f,2f,3f)
        assertEquals(-3f,ray.x,.00001f)
        assertEquals(2f,ray.y,.00001f)
        assertEquals(1f,ray.z,.00001f)
        flat()
        var previous=0f
        for(j in -200..200) {
            light.eye.set(2f,j*.001f,0f)
            val value=red()
            if(j> -200)assertTrue(abs(previous-value)<.003f)
            previous=value
        }
        light.eye.set(0f,0f,0f)
        assertTrue(red().isFinite())
    }

    @Test fun frameColorsStayBoundedAndNeverChangeTheInspectionMesh() {
        val cloth=Silk()
        val m=FlightMotion()
        val dt=1f/72f
        val old=SilkSurface()
        val us=light.u.copyOf()
        val vs=light.v.copyOf()
        for(i in us.indices)assertTrue(us[i] in 0f..1f && vs[i] in 0f..1f)
        assertTrue(us.size==SilkSurface.SIZE && vs.size==us.size)
        for(frame in 0..1008) {
            val t=frame*dt
            m.advance(dt,18f,.7f,smoothStep(8f,10f,t),smoothStep(3f,1f,t),sin(t),.3f*sin(t*.3f))
            with(m){ cloth.advance(dt,bank,lean,perch,dive,phase,beat) }
            if(frame%6!=0)continue
            old.update(cloth,t,1f)
            mesh.update(cloth,t,1f)
            assertArrayEquals(old.red,mesh.red,0f)
            assertArrayEquals(old.green,mesh.green,0f)
            assertArrayEquals(old.blue,mesh.blue,0f)
            mesh.geometry(cloth,t)
            light.eye.set(.5f*sin(t),.78f,1.8f)
            light.sun.set(cos(t),sin(t),0f)
            light.sky.set(.6f,.8f,0f)
            light.shade(mesh,1.24f,1.34f,.98f,1.2f,1f,1f,0f)
            assertArrayEquals(old.x,mesh.x,0f)
            assertArrayEquals(old.y,mesh.y,0f)
            assertArrayEquals(old.z,mesh.z,0f)
            assertArrayEquals(old.indices,mesh.indices)
            for(i in mesh.x.indices) {
                assertTrue(mesh.red[i] in 0f.. .72f)
                assertTrue(mesh.green[i] in 0f.. .16f && mesh.blue[i] in 0f.. .16f)
                assertTrue(mesh.red[i]>mesh.green[i]*2 && mesh.red[i]>mesh.blue[i]*2)
            }
        }
        assertArrayEquals(us,light.u,0f)
        assertArrayEquals(vs,light.v,0f)
    }
}
