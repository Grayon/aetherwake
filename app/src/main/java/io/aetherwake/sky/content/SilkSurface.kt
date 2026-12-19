package io.aetherwake.sky.content

import kotlin.math.*

/** Render the 96 Hz cloth in the saddle frame, in metres before the mount's scale.
 * The half-steps are Catmull-Rom samples of the simulated fibres. Slight puckering
 * across the weave catches rim light. The offline inspector keeps its fixed-light
 * tints. The Stage uses this exact geometry with live SilkLighting. */
internal class SilkSurface {
    companion object {
        const val W=Silk.COLS*2-1
        const val H=Silk.ROWS*2-1
        const val LENGTH_SCALE=.585f
        const val WIDTH_SCALE=.432f
        const val THREADS=W-1
        const val TIP=5
        const val SIZE=W*H+THREADS*TIP*2
        private const val WARP=Silk.COLS
    }
    val x=FloatArray(SIZE)
    val y=FloatArray(SIZE)
    val z=FloatArray(SIZE)
    val red=FloatArray(SIZE)
    val green=FloatArray(SIZE)
    val blue=FloatArray(SIZE)
    val indices=ShortArray(6*((W-1)*(H-1)+THREADS*TIP))
    private val wrinkle=FloatArray(W*H)
    private val weave=FloatArray(W*H)

    init {
        var k=0
        fun panel(a:Int,b:Int,c:Int,d:Int) {
            indices[k++]=a.toShort();indices[k++]=b.toShort();indices[k++]=c.toShort()
            indices[k++]=c.toShort();indices[k++]=d.toShort();indices[k++]=a.toShort()
        }
        for(i in 0 until W*H) {
            val a=i%W;val b=i/W
            if(a>0&&b>0)panel(i-W-1,i-W,i,i-1)
            val q=a.toFloat()/(W-1)
            val v=b.toFloat()/(H-1)
            wrinkle[i]=(.00261f*sin(q*13.1f+1.99f*sin(v*8f))+.00117f*cos(q*21f-v*12.3f))*
                smoothStep(.008f,.17f,v)
            weave[i]=(.78f+.147f*sin(17.2f*q+3.7f*v)+.086f*cos(24f*q-8.4f*v))*
                (if(a%2==0) 1f else .78f)
        }
        for(j in 0 until THREADS) for(p in 0 until TIP) {
            val i=W*H+2*(j*TIP+p)
            val prev=if(p>0)i-2 else W*(H-1)+j
            panel(prev,prev+1,i+1,i)
        }
        check(k==indices.size)
    }

    private fun half(a:Float,b:Float,c:Float,d:Float)=(9f*(b+c)-(a+d))*.0625f

    private fun resample(q:FloatArray,p:FloatArray) {
        for(r in 0 until Silk.ROWS) {
            val mid=q[r*WARP+WARP/2]
            val offset=mid*(LENGTH_SCALE-WIDTH_SCALE)
            val row=2*r*W
            for(c in 0 until WARP) p[row+c*2]=offset+q[r*WARP+c]*WIDTH_SCALE
            for(c in 0 until W/2) {
                val i=row+2*c+1
                p[i]=half(p[max(row,i-3)],p[i-1],p[i+1],p[min(row+W-1,i+3)])
            }
        }
        for(sample in 0 until H/2) for(c in 0 until W) {
            val r=2*sample+1
            val i=r*W+c
            p[i]=half(p[max(0,r-3)*W+c],p[i-W],p[i+W],p[min(H-1,r+3)*W+c])
        }
        // Gather the first centimetres inside the neck knot. Keep the
        // centreline and the distances in the physics grid unchanged.
        for(r in 0..2) {
            val width=when(r) { 0->.38f; 1->.64f; else->.89f }
            val mid=p[r*W+W/2]
            for(c in 0 until W) {
                val i=r*W+c
                p[i]=mid+(p[i]-mid)*width
            }
        }
    }

    // A travelling torsional fold about each row's actual centreline.
    // Twist is limited near the knot. The ends curl independently as
    // the material unrolls. Rotating the weft preserves its thread length.
    private fun drape(time:Float) {
        for(r in 1 until H) {
            val centre=r*W+W/2
            val u=r.toFloat()/(H-1)
            val b=min(centre+W,W*H-1-W/2)
            val a=centre-W
            val ax=x[b]-x[a];val ay=y[b]-y[a];val az=z[b]-z[a]
            val inv=1f/sqrt(ax*ax+ay*ay+az*az+1e-12f)
            val tx=ax*inv;val ty=ay*inv;val tz=az*inv
            val phase=14.7f*u-5.08f*time+.48f*sin(7.6f*u-3.7f*time)
            val amplitude=smoothStep(.0f,.27f,u)
            val twist=amplitude*(.752f*sin(phase)+.25f*sin(phase*1.93f+.25f))
            val cs=cos(twist);val sn=sin(twist)
            val curl=.26f*sin(phase+.51f)*amplitude
            for(c in 0 until W) {
                val i=r*W+c
                val dx=x[i]-x[centre];val dy=y[i]-y[centre];val dz=z[i]-z[centre]
                val proj=(tx*dx+ty*dy+tz*dz)*(1f-cs)
                val q=(c-W/2)*2f/(W-1)
                val billow=wrinkle[i]+.012f*curl*q*q
                val perp=sqrt(dx*dx+dy*dy+dz*dz).coerceAtLeast(.004f)
                val flex=sn+billow*(if(q<0f)-1f else 1f)/perp
                x[i]=x[centre]+cs*dx+flex*(ty*dz-tz*dy)+tx*proj
                y[i]=y[centre]+cs*dy+flex*(tz*dx-tx*dz)+ty*proj
                z[i]=z[centre]+cs*dz+flex*(tx*dy-ty*dx)+tz*proj
            }
        }
    }

    private var source:Silk?=null
    private var generation=0L
    private var clockBits=0

    fun invalidate() { source=null }

    fun current(silk:Silk,time:Float) =
        source===silk && generation==silk.generation && clockBits==time.toRawBits()

    fun update(silk:Silk,time:Float,light:Float) {
        invalidate()
        build(silk,time,light,true)
    }

    /** Only geometry is cached here. The eye and illumination can move while paused. */
    fun geometry(silk:Silk,time:Float):Boolean {
        if(current(silk,time))return false
        invalidate()
        build(silk,time,0f,false)
        generation=silk.generation
        clockBits=time.toRawBits()
        source=silk
        return true
    }

    private fun build(silk:Silk,time:Float,light:Float,inspection:Boolean) {
        resample(silk.x,x)
        resample(silk.y,y)
        resample(silk.z,z)
        drape(time)
        if(inspection)for(i in 0 until W*H) {
            val c=i%W
            val l=if(c>0)i-1 else i
            val r=if(c<W-1)i+1 else i
            val a=if(i<W)i else i-W
            val b=if(i>=(H-1)*W)i else i+W
            val ux=x[r]-x[l];val uy=y[r]-y[l];val uz=z[r]-z[l]
            val vx=x[b]-x[a];val vy=y[b]-y[a];val vz=z[b]-z[a]
            val nx=uy*vz-uz*vy;val ny=uz*vx-ux*vz;val nz=ux*vy-uy*vx
            val inv=1f/sqrt(nx*nx+ny*ny+nz*nz+1e-12f)
            val diffuse=abs(nx*.456f+ny*.813f-nz*.335f)*inv
            val glint=diffuse*diffuse*diffuse
            val selvedge=if(c==0||c==W-1).038f*(.62f+.38f*diffuse) else 0f
            val hue=weave[i]*(.106f+.517f*diffuse+.147f*glint)*light
            red[i]=hue+selvedge
            green[i]=.028f*hue+.014f*glint*light+.38f*selvedge
            blue[i]=.037f*hue+.011f*glint*light+.086f*selvedge
        }
        // Short threads continue along the final material tangent. A tiny
        // divergent flutter and staggered ends leave visible gaps at the hem.
        for(j in 0 until THREADS) {
            val a=W*(H-1)+j
            val b=a+1
            val amp=2.04f+1.07f*cos(4.3f*j)
            for(k in 0 until TIP) {
                val t=(k+1).toFloat()/TIP
                val phase=16f*time+j*2.31f-4f*t
                val spread=.27f*(1f-.85f*t)
                val dx=t*t*.0031f*sin(phase)
                val dy=t*t*.0025f*cos(phase+.6f)
                for(h in 0..1) {
                    val i=W*H+2*(j*TIP+k)+h
                    val q=.5f+spread*(2*h-1)
                    x[i]=x[a]+q*(x[b]-x[a])+t*amp*(x[a]-x[a-W])+dx
                    y[i]=y[a]+q*(y[b]-y[a])+t*amp*(y[a]-y[a-W])+dy
                    z[i]=z[a]+q*(z[b]-z[a])+t*amp*max(.0057f,z[a]-z[a-W])
                    if(inspection) {
                        red[i]=red[a]*(1f-.44f*t)
                        green[i]=green[a]*(1f-.3f*t)
                        blue[i]=blue[a]
                    }
                }
            }
        }
    }
}
