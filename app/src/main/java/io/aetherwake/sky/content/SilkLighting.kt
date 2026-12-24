package io.aetherwake.sky.content

import io.aetherwake.sky.content.SilkSurface.Companion.H
import io.aetherwake.sky.content.SilkSurface.Companion.SIZE
import io.aetherwake.sky.content.SilkSurface.Companion.THREADS
import io.aetherwake.sky.content.SilkSurface.Companion.TIP
import io.aetherwake.sky.content.SilkSurface.Companion.W
import kotlin.math.*

/**
 * Two-sided dyed silk. The existing 96 Hz solver feeds both paths. The live
 * pennant writes RGB after the drape and twist, leaving inspection unchanged.
 * All points and directions below are in the moving knot's frame.
 */
internal class SilkLighting {
    /** Inverse rotation without allocating a quaternion or vector per light. */
    class Frame {
        private var x=0f; private var y=0f; private var z=0f; private var w=1f
        fun orient(qx:Float,qy:Float,qz:Float,qw:Float) {
            x=-qx; y=-qy; z=-qz; w=qw
        }
        fun local(out:Ray,a:Float,b:Float,c:Float) {
            val u=y*c-z*b; val v=z*a-x*c; val t=x*b-y*a
            out.set(a+2f*(w*u+y*t-z*v),b+2f*(w*v+z*u-x*t),c+2f*(w*t+x*v-y*u))
        }
    }

    class Ray {
        var x=0f; var y=0f; var z=0f
        fun set(a:Float,b:Float,c:Float) { x=a; y=b; z=c }
    }

    val eye=Ray()
    val sky=Ray()
    val sun=Ray()
    val lamp=Ray()
    val rail=Ray()
    val u=FloatArray(SIZE)
    val v=FloatArray(SIZE)
    private val dye=FloatArray(W*H)
    private val nap=FloatArray(W*H)

    init {
        // Thread coordinates never slide over the moving surface. The last
        // 44 texels continue out of the woven hem along the unbound fibres.
        for(i in 0 until W*H) {
            val c=i%W
            val r=i/W
            u[i]=(.5f+63f*c/(W-1))/64f
            v[i]=(.5f+979f*r/(H-1))/1024f
            val hem=c==0 || c==W-1
            val slub=cos(.62f*r+1.97f*c)*sin(.156f*r+.75f*c)
            val thread=sin(.11f*r+4.6f*c)
            dye[i]=(.919f+.099f*thread+.059f*slub)*(if(hem).95f else 1f)*
                (.51f+.49f*smoothStep(0f,7f,r.toFloat()))
            nap[i]=if(hem)1.48f+.42f*slub else .90f+.15f*thread+.087f*slub
        }
        for(j in 0 until THREADS)for(k in 0 until TIP)for(side in 0..1) {
            val i=W*H+2*(j*TIP+k)+side
            val t=(k+1f)/TIP
            val span=.27f*(1f-.85f*t)
            u[i]=(.5f+63f*(j+.5f+span*(2*side-1))/(W-1))/64f
            v[i]=(979.5f+t*43f)/1024f
        }
    }

    // Elongated half-vector lobes of interlaced threads. The long warp
    // dominates the satin face. A wider, weaker lobe belongs to the weft.
    // A finite-width source keeps the backlit limit L = -V continuous.
    private fun sheen(nh:Float,th:Float,hh:Float):Float {
        val inv=1f/(hh+.034f)
        val n=nh*nh*inv
        val t=th*th*inv
        val b=max(0f,hh*inv-n-t)
        val warp=1f/(1f+16f*t+1.9f*b)
        val weft=1f/(1f+4f*t+12f*b)
        return (.48f*n+.52f*hh*inv)*(.78f*warp*warp+.22f*weft*weft)
    }

    /** Colour grade and daylight come directly from SkyPassage. The lantern
     * positions are in cloth units, but their falloff is in metres. */
    fun shade(mesh:SilkSurface,daylight:Float,redLight:Float,greenLight:Float,blueLight:Float,
              storm:Float,eyePass:Float,lampScale:Float)=with(mesh) {
        val exposure=.56f+.546f*daylight+.53f*eyePass
        val sunPower=(1f-.29f*storm)*(.29f+.71f*redLight)
        val skyPower=.74f+.26f*redLight
        val ambient=(.042f+.017f*daylight+.024f*eyePass)*(.63f+.37f*redLight)
        val bounce=.054f*greenLight
        val blueSky=.066f*blueLight
        val metres2=lampScale*lampScale
        for(i in 0 until W*H) {
            val c=i%W
            val r=i/W
            val a=if(c>0)i-1 else i
            val b=if(c<W-1)i+1 else i
            val l=if(r>0)i-W else i
            val h=if(r<H-1)i+W else i
            val dx=x[b]-x[a]; val dy=y[b]-y[a]; val dz=z[b]-z[a]
            val wx=x[h]-x[l]; val wy=y[h]-y[l]; val wz=z[h]-z[l]
            val ti=1f/sqrt(wx*wx+wy*wy+wz*wz+1e-12f)
            val tx=wx*ti; val ty=wy*ti; val tz=wz*ti
            val ax=dy*tz-dz*ty; val ay=dz*tx-dx*tz; val az=dx*ty-dy*tx
            val ni=1f/sqrt(ax*ax+ay*ay+az*az+1e-12f)
            val nx=ax*ni; val ny=ay*ni; val nz=az*ni
            val px=x[i]; val py=y[i]; val pz=z[i]
            val ex=eye.x-px; val ey=eye.y-py; val ez=eye.z-pz
            val vi=1f/sqrt(ex*ex+ey*ey+ez*ez+1e-10f)
            val vx=ex*vi; val vy=ey*vi; val vz=ez*vi
            val nv=(nx*vx+ny*vy+nz*vz).coerceIn(-1f,1f)
            val tv=tx*vx+ty*vy+tz*vz
            // Blend front and reverse illumination at a silhouette. A hard
            // normal flip here would sparkle on the edge of a moving fold.
            val side=nv/sqrt(nv*nv+.014f)
            val edge=1f-abs(nv)
            val fuzz=edge*edge*(.95f-.61f*tv*tv)*nap[i]
            val ns=nx*sun.x+ny*sun.y+nz*sun.z
            val nk=nx*sky.x+ny*sky.y+nz*sky.z
            val vs=vx*sun.x+vy*sun.y+vz*sun.z
            val vk=vx*sky.x+vy*sky.y+vz*sky.z
            val reflected=.5f*(abs(ns)+side*ns)
            val transmitted=abs(ns)-reflected
            val lit=.5f*(abs(nk)+side*nk)
            val key=sunPower*(.388f*reflected+.159f*transmitted*(.76f-.21f*vs))
            val fill=skyPower*(.198f*lit*lit+.094f*(abs(nk)-lit))
            val back=transmitted*max(0f,-vs)
            val spec=sheen(nv+ns,tv+tx*sun.x+ty*sun.y+tz*sun.z,2f+2f*vs)
            val soft=sheen(nv+nk,tv+tx*sky.x+ty*sky.y+tz*sky.z,2f+2f*vk)
            // Forward scatter rises when a backlit fold faces the viewer.
            // Sparse fibres at the turned hem lose dye and pick up a warm rim.
            val scatter=.186f*back*back*sunPower
            val wear=if(c==0 || c==W-1) .068f*nap[i]*(.38f+abs(ns)+.41f*lit) else 0f
            val glint=nap[i]*(.193f*reflected*spec*sunPower+.117f*lit*soft*skyPower)
            val rim=fuzz*(.079f+.149f*back+.082f*lit)

            // Signed second differences, evaluated two samples out on each
            // thread. Valleys lose skylight while convex ridges keep it.
            val j=min(2,min(c,W-1-c))
            val k=min(2,min(r,H-1-r))*W
            val across=nx*(x[i-j]+x[i+j]-2f*px)+ny*(y[i-j]+y[i+j]-2f*py)+nz*(z[i-j]+z[i+j]-2f*pz)
            val along=nx*(x[i-k]+x[i+k]-2f*px)+ny*(y[i-k]+y[i+k]-2f*py)+nz*(z[i-k]+z[i+k]-2f*pz)
            val hollow=max(0f,side*across*112f)+max(0f,side*along*42f)
            val shade=1f-.51f*smoothStep(.022f,.707f,hollow)

            var oil=0f
            if(lampScale>0f) {
                oil=lantern(lamp.x-px,lamp.y-py,lamp.z-pz,nx,ny,nz,side,metres2,2.52f)
                oil+=.48f*lantern(rail.x-px,rail.y-py,rail.z-pz,nx,ny,nz,side,metres2,2.23f)
            }
            val silk=exposure*dye[i]*((ambient+fill)*shade+(key+scatter)*(.35f+.65f*shade))
            // Preserve dye through hot grazing lobes and storm flashes.
            val fibre=exposure*(rim+glint+wear)*shade
            val shoulder=max(0f,fibre-.16f)
            val thread=min(fibre,.16f)+.24f*shoulder/(.24f+shoulder)
            val glow=oil*dye[i]*shade
            val total=silk+thread+glow+.116f*dye[i]*eyePass*shade
            val bright=max(0f,total-.51f)
            red[i]=min(total,.51f)+.21f*bright/(.21f+bright)
            green[i]=silk*.022f+thread*(.203f+bounce)+glow*.078f+.10f*wear
            blue[i]=silk*.046f+thread*(.17f+blueSky)+glow*.033f
        }
        for(j in 0 until THREADS)for(k in 0 until TIP) {
            val a=W*(H-1)+j
            val t=(k+1f)/TIP
            for(side in 0..1) {
                val i=W*H+2*(j*TIP+k)+side
                val o=a+side
                val p=a+1-side
                val fade=1f-.34f*t
                red[i]=(.74f*red[o]+.26f*red[p])*fade
                green[i]=(.74f*green[o]+.26f*green[p])*(1f-.17f*t)
                blue[i]=(.74f*blue[o]+.26f*blue[p])*(1f-.28f*t)
            }
        }
    }

    private fun lantern(x:Float,y:Float,z:Float,nx:Float,ny:Float,nz:Float,
                        side:Float,metres2:Float,radius:Float):Float {
        val d2=x*x+y*y+z*z
        val range=d2*metres2
        val gate=max(0f,1f-range/(radius*radius))
        val nl=(nx*x+ny*y+nz*z)/sqrt(d2+1e-10f)
        return (.24f+.52f*abs(nl)+.23f*side*nl)*gate*gate*.32f/(.81f+range)
    }
}
