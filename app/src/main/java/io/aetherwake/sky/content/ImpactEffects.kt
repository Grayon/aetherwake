package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameObject
import io.aetherwake.sky.content.DynamicSurface.Companion.rgba
import kotlin.math.*

/**
 * Thin, translucent soot behind the incandescent parts of an impact. The additive
 * pass cannot absorb light. Keep a fixed set of plumes, independent of the lifetime
 * of the flash, so sparks can go out before the remaining smoke blows away.
 */
internal class ImpactEffects(parent:Entity,resources:FlightResources) {
    private class Plume {
        var id=-1
        var age=0f
        var life=0f
        var x=0f
        var y=0f
        var z=0f
        var radius=0f
        var submerged=false
    }
    private val pool=Array(16){ Plume() }
    private val spokes=10
    // At most twelve marks on the visible broadside. Keep the original
    // 48 impact fans available even when every compartment is alight.
    private val fans=pool.size*3+12*7
    private val count=fans*(spokes+1)
    private val mesh=DynamicSurface(resources,parent,"ImpactSoot",count,ShortArray(fans*spokes*3){ n ->
        val base=n/(spokes*3)*(spokes+1)
        (base+if(n%3==0)0 else 1+((n/3+n%3-1)%spokes)).toShort()
    },180f,BlendingMode.TRANSPARENT,sortBias=-6f)
    private val zero=rgba(0f,0f,0f,0f)
    private val dx=FloatArray(spokes){cos(it*6.2831853f/spokes)}
    private val dy=FloatArray(spokes){sin(it*6.2831853f/spokes)}
    private var cursor=0
    private var visible=false

    init { mesh.entity.enabled=false }

    fun accept(o:GameObject,diameter:Float,underwater:Boolean) {
        if(diameter<1.4f || o.z> -5f) return
        var oldest=pool[0]
        for(p in pool) {
            if(p.id==o.id) return
            if(p.id==-1 || p.age>oldest.age && oldest.id!=-1) oldest=p
        }
        oldest.id=o.id
        oldest.age=o.age
        oldest.life=if(diameter>8f)2.35f else 1.32f
        oldest.radius=min(diameter*.51f,-o.z*.082f)
        oldest.x=o.x
        oldest.y=o.y
        oldest.z=o.z
        oldest.submerged=underwater
    }

    fun advance(dt:Float) {
        for(p in pool) if(p.id>=0) {
            p.age+=dt
            if(p.age>=p.life)p.id=-1
        }
    }

    /** Irregular, dark plate seated on the original mount plane. The second
     *  pass folds the exposed metal at the rim. World-up soot rolls aft. */
    private fun scorch(f:HullFires.Breach) {
        if(cursor+7*(spokes+1)>count)return
        val a=f.phase
        val b=f.basis
        val r=f.radius
        val opacity=f.opacity
        val side=sign(f.u)
        for(i in 0..1) {
            val d=side*r*(if(i==0)-.17f else -.078f)
            val x=f.x+b.nx*d
            val y=f.y+b.ny*d
            val z=f.z+b.nz*d
            val width=if(i==0)1.42f else .86f
            mesh.point(cursor++,x,y,z,rgba(.006f,.003f,.004f,.99f*opacity))
            for(k in 0 until spokes) {
                val scale=r*width*(1f+.22f*cos(a+3.13f*k)+.14f*sin(2.18f*k+a))
                val u=dx[k]*scale
                val v=dy[k]*scale*.82f
                val metal=.28f+.21f*cos(a+4.64f*k)
                val heat=metal*f.heat
                val edge=if(i==0)zero else rgba(.007f+.17f*heat,.006f+.026f*heat,
                    .008f+.016f*metal,(.29f+.33f*metal)*opacity)
                mesh.point(cursor++,x+b.wx*u+b.ux*v,y+b.wy*u+b.uy*v,z+b.wz*u+b.uz*v,edge)
            }
        }
        if(f.power<.02f)return
        val rise=f.age*.48f
        for(i in 0..4) {
            val q=(rise+i*.2f)%1f
            if(q>rise)continue
            val phase=a+2.4f*i+q*2.3f
            val drift=r*q*(2.67f+.81f*cos(a))
            val x=f.x+drift*(.96f*b.wx-.28f)+r*.23f*sin(phase)
            val y=f.y+r*(.29f+q*(2.65f+.43f*sin(phase))+.59f*q*q)
            val z=f.z+r*(.18f+.45f*q)+.58f*drift*b.wz
            val alpha=sqrt(f.power)*smoothStep(0f,.17f,q)*smoothStep(1f,.53f,q)
            val hot=smoothStep(.47f,.04f,q)
            mesh.point(cursor++,x,y,z,rgba(.003f+.16f*hot,.005f+.021f*hot,.009f,.94f*alpha))
            val radius=r*(.56f+1.25f*q)*(.94f+.18f*cos(phase))
            for(k in 0 until spokes) {
                val scale=radius*(1f+.23f*sin(phase+3f*k)+.12f*cos(1.72f*k+phase))
                mesh.point(cursor++,x+scale*dx[k],y+scale*dy[k]*.89f,z,zero)
            }
        }
    }

    fun flush(g:Game,fires:HullFires) {
        cursor=0
        val pack=mesh.ready
        var active=false
        for(i in 0 until fires.count) {
            val f=fires.breaches[i]
            if(f.opacity>.01f && cursor+7*(spokes+1)<=12*7*(spokes+1)) {
                active=true
                if(!pack)break
                scorch(f)
            }
        }
        for(p in pool) {
            if(p.id<0) continue
            val t=p.age/p.life
            val alpha=smoothStep(.032f,.21f,t)*smoothStep(1f,.35f,t)
            if(alpha<.01f)continue
            active=true
            if(!pack)break
            val seed=p.id%121
            val hot=smoothStep(.43f,0f,t)
            val r=p.radius
            val x=p.x+.52f*r*t*sin(seed*2.71f)
            val y=p.y+r*t*(if(p.submerged)2.3f else 1.46f)
            val focus=hypot(x+g.aimX*Game.SLOPE_X*p.z,y+g.aimY*Game.SLOPE_Y*p.z)
            val opacity=alpha*(.56f+.44f*smoothStep(0f,-p.z*.12f,focus))
            val color=if(p.submerged)rgba(.065f,.14f,.17f,.11f*opacity)
                else rgba(.032f+.14f*hot,.033f+.034f*hot,.039f,.21f*opacity)
            for(i in 0..2) {
                val a=seed*2.31f+i*2.13f+t*(if(i==1)-.95f else .68f)
                val v=r*(.18f+.54f*t)*(.64f+.19f*i)
                val px=x+cos(a)*v
                val py=y+sin(a)*v
                val radius=r*(.35f+1.02f*sqrt(t))*(1f-.14f*i)
                val z=p.z+r*(.31f+.03f*i)
                mesh.point(cursor++,px,py,z,color)
                val bump=.18f*sin(2f*a)
                for(k in 0 until spokes) {
                    val radial=radius*(if(k%2==0)1f+bump else 1f-bump)
                    mesh.point(cursor++,px+dx[k]*radial,py+dy[k]*radial*.86f,z,zero)
                }
            }
        }
        if(visible!=active) {
            mesh.entity.enabled=active
            visible=active
        }
        if(active)mesh.flush { mesh.clearFrom(cursor) }
    }
    fun reset() {
        for(p in pool)p.id=-1
        mesh.entity.enabled=false
        visible=false
    }
}
