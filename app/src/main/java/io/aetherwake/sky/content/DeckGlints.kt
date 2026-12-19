package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Two broken specular tracks over the static reflection and contact shadows.
 *  The wet fibres stay attached to the planks as the viewer moves. */
internal class DeckGlints(pier:Entity,resources:FlightResources) {
    private class Fibre(val x:Float,val y:Float,val z:Float,val dx:Float,val dz:Float,val gain:Float)
    private val fibres=ArrayList<Fibre>(COUNT)
    private val mesh=DynamicSurface(resources,pier,"Lantern reflection",COUNT*5,ShortArray(COUNT*12) {
        val center=it/12*5
        val side=it/3%4
        (center+when(it%3){0->0;1->1+side;else->1+(side+1)%4}).toShort()
    },1.5f,BlendingMode.ADD)

    init {
        mesh.entity.enabled=false
        val random=Random(684)
        fun sample()=random.nextFloat()
        val black=DynamicSurface.rgba(0f,0f,0f)
        // Rows 7..13 in jetty.py. Interpolate the two facets of the cupping
        // on either side of each board centre, with a small depth bias.
        val bias=floatArrayOf(-.000412f,-.000964f,.000526f,-.001091f,-.001256f,.000138f,.000479f)
        val cup=floatArrayOf(.001869f,.002839f,.001090f,.001350f,.002714f,.002912f,.001383f)
        fun height(row:Int,x:Float,z:Float):Float {
            val d=abs(z-(.3586f+.13714286f*row))/.06455f
            return .00072f+bias[row]+.0012f*sin(4.35f*(x+.58f)+7f+row)-
                cup[row]*max(.66f*d,1.66f*d-.66f)
        }
        val rows=intArrayOf(0,1,1,0,1,2)
        while(fibres.size<COUNT) {
            val near=fibres.size<NEAR
            val x:Float
            val z:Float
            val row:Int
            if(near) {
                x=-.533f+.127f*sample()
                z=if(sample()<.34f)1.026f+.069f*sample() else 1.128f+.099f*sample()
                row=if(z<1.11f)5 else 6
            } else {
                row=rows[(fibres.size-NEAR)%rows.size]
                // The folded wing masks the far light over boards 10..12.
                z=if(row==2).579f+.024f*sample() else .3586f+.13714286f*row+.088f*(sample()-.5f)
                x=1.595f-.679f*(z+.56f)+.19f*(sample()-.5f)
            }
            val w=if(near).004f+.011f*sample() else .006f+.019f*sample()
            val h=if(near).0012f+.0015f*sample() else .0021f+.0022f*sample()
            // Keep clear of the nail heads, front ironwork, cleat and rope.
            if(near) {
                if(abs(x+.47f)<.013f+w &&
                    (abs(z-1.079f)<.014f||abs(z-1.147f)<.014f||abs(z-1.215f)<.014f))continue
                if(z>1.199f && x-w<-.519f)continue
            } else {
                if(abs(x-.919f)<.017f+w)continue
            }
            val i=5*fibres.size
            fun end(index:Int,u:Float,v:Float)=mesh.point(index,u,height(row,u,v),v,black)
            end(i+1,x-w,z)
            end(i+2,x,z-h)
            end(i+3,if(near)minOf(x+w,-.405f) else x+w,z)
            end(i+4,x,z+h)
            val gain=if(near).132f+.342f*sample() else (.148f+.517f*sample())*if(row==2).42f else 1f
            fibres+=Fibre(x,height(row,x,z),z,.036f*(sample()-.5f),.071f*(sample()-.5f),gain)
        }
    }

    private var settled=0
    private var previousX=0f
    private var previousZ=0f
    private var previousFarX=0f
    private var previousFarZ=0f
    private var previousPower=-1f

    fun update(eye:Vector3?,power:Float) {
        if(settled<4) { settled++; return }
        if(eye==null || !power.isFinite() || power !in .1f..1f ||
            eye.x !in -2f..2f || eye.y !in .11f..2.1f || eye.z !in 1.36f..4.8f) {
            mesh.entity.show(false)
            previousPower=-1f
            return
        }
        val a=.111f/(eye.y+.111f)
        val cx=-.457f+(eye.x+.457f)*a
        val cz=.935f+(eye.z-.935f)*a
        val b=.492f/(eye.y+.492f)
        val fx=1.595f+(eye.x-1.595f)*b
        val fz=-.56f+(eye.z+.56f)*b
        val strength=power*((eye.z-1.36f)*3.5f).coerceIn(0f,1f)
        if(abs(previousPower-strength)<.017f && abs(previousX-cx)<.0015f &&
            abs(previousZ-cz)<.002f && abs(previousFarX-fx)<.0035f && abs(previousFarZ-fz)<.004f)return
        // A narrow lobe transverse to the eye-to-flame axis and a broad one
        // along it. The far lamp travels diagonally along the far side of the deck.
        val slope=(1.595f-eye.x)/(eye.z+.56f)
        var visible=false
        val pack=mesh.ready
        for(i in fibres.indices) {
            val f=fibres[i]
            val u:Float
            val v:Float
            if(i<NEAR) {
                u=(f.x+f.dx-cx)*31f
                v=(f.z+f.dz-cz)*8.6f
            } else {
                val along=f.z-fz
                u=(f.x+f.dx-fx+along*slope)*17.7f
                v=(along+f.dz)*1.74f
            }
            val lobe=1f+u*u+v*v
            val light=f.gain*strength/(lobe*lobe)
            if(light>.003f)visible=true
            if(pack)mesh.point(i*5,f.x,f.y,f.z,DynamicSurface.rgba(light,.642f*light,.292f*light))
            else if(visible)break
        }
        mesh.entity.show(visible)
        if(visible && !mesh.flush()) {
            previousPower=-1f
            return
        }
        previousPower=strength
        previousX=cx
        previousZ=cz
        previousFarX=fx
        previousFarZ=fz
    }

    private companion object {
        const val NEAR=66
        const val COUNT=112
    }
}
