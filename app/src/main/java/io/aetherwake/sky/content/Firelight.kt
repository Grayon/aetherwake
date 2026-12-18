package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.*
import io.aetherwake.sky.content.DynamicSurface.Companion.rgba
import kotlin.math.*

/**
 * One additive draw for all the ruptures. A broad body and a thinner crest
 * lean independently and intersect at the metal. Their roots move with the
 * plate, their tops rise along gravity. Both eyes see the same geometry.
 */
internal class Firelight(parent:Entity,resources:FlightResources) {
    private companion object {
        const val COLS=7
        const val ROWS=8
        const val PATCH=COLS*ROWS
        const val COUNT=12*2*2 // simultaneous plumes, layers, temporal samples
        fun indices():ShortArray {
            val patch=DynamicSurface.grid(COLS,ROWS)
            return ShortArray(COUNT*patch.size) {
                (it/patch.size*PATCH+patch[it%patch.size]).toShort()
            }
        }
    }
    private val texture=resources.own(TextureResource.load("air/cinders.png",LoadType.FROM_ASSETS,
        TextureCreateOption().apply { colorSpace=TextureColorSpace.RAW })) { it.close() }
    private val mesh=DynamicSurface(resources,parent,"Combustion",COUNT*PATCH,indices(),
        210f,BlendingMode.ADD,sortBias=-5f,textured=true).apply {
        material.setBaseColorTexture(texture)
        entity.enabled=false
    }
    private var cursor=0
    fun begin() { cursor=0 }
    fun end() {
        mesh.entity.show(cursor>0)
        if(cursor>0)mesh.flush { mesh.clearFrom(cursor) }
    }

    fun vent(f:HullFires.Breach,energy:Float) {
        if(cursor+4*PATCH>COUNT*PATCH || f.z> -4f || energy<.013f)return
        if(!mesh.ready) {
            // Two layers with two temporal samples each still occupy this batch.
            cursor+=4*PATCH
            return
        }
        val size=f.radius
        val basis=f.basis
        val side=sign(f.u)
        val clock=f.age
        for(layer in 0..1) {
            val a=f.phase+1.423f*layer
            val rate=if(layer==0)27.1f+5.2f*cos(a) else 38.7f+4.8f*sin(a)
            val phase=clock*rate+a*18.128f
            val tile=phase.toInt()
            val fade=phase-tile
            val power=energy*(if(layer==0).942f else .623f)
            val pin=(if(layer==0).24f else .439f)*size*side
            val span=size*(if(layer==0)1.426f else .939f)
            val height=size*(if(layer==0)2.52f else 1.89f)*(.967f+.13f*cos(a)+.12f*sin(clock*5.1f-a))
            val dx=size*(.79f*basis.wx-.31f+.26f*cos(a))
            val dz=size*(.47f*basis.wz+.16f*sin(a))
            val px=f.x+pin*basis.nx+size*.27f*cos(a)
            val py=f.y+pin*basis.ny-size*.53f
            val pz=f.z+pin*basis.nz
            val r0=rgba(power*(1-fade),power*(1-fade),power*(1-fade))
            val r1=rgba(power*fade,power*fade,power*fade)
            val v0=((tile ushr 3) and 7)*.125f
            val v1=(((tile+1) ushr 3) and 7)*.125f
            val u0=(tile and 7)*.125f
            val u1=((tile+1) and 7)*.125f
            for(j in 0 until ROWS) {
                val y=j.toFloat()/(ROWS-1)
                val v=(2.5f+123f*y)/1024f
                val twist=sin(clock*5.14f+a-y*7f)
                val lean=dx*y*y+size*(.12f*y*twist+.13f*sin(a)*y)
                val across=span*(.86f+.19f*y+.096f*twist)
                for(i in 0 until COLS) {
                    val u=i.toFloat()/(COLS-1)
                    val h=2f*u-1
                    val tx=px+lean+h*across
                    val ty=py+height*y+size*h*(.13f*sin(a)+.069f*twist)
                    val tz=pz+dz*y*y+size*(.31f-.36f*h*h+.27f*h*basis.wz)
                    val s=(2.5f+123f*(if(layer==1)1-u else u))/1024f
                    mesh.texel(cursor,tx,ty,tz,r0,u0+s,v0+v)
                    mesh.texel(cursor+PATCH,tx,ty,tz,r1,u1+s,v1+v)
                    cursor++
                }
            }
            cursor+=PATCH
        }
    }
}
