package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GameObject
import io.aetherwake.sky.MISSILE_NOZZLE
import io.aetherwake.sky.atEmitter
import io.aetherwake.sky.GamePhase
import io.aetherwake.sky.GameKun
import io.aetherwake.sky.content.DynamicSurface.Companion.rgba
import kotlin.math.*

/** One additive batch for trajectories, combustion and weather. Only the dim, drifting
 * smoke uses transparency. Both share the same metre coordinates as the targets. */
internal class LightField(parent:Entity,private val resources:FlightResources) {
    private val cells=4096
    private val smallCells=640
    private val mediumCells=1536
    private fun batch(parent:Entity,name:String,size:Int)=DynamicSurface(resources,parent,name,size*4,ShortArray(size*6) { n ->
        (4*(n/6)+when(n%6){0,5->0;1->1;2,3->2;else->3}).toShort()
    },420f,BlendingMode.ADD,sortBias=-4f)
    private val mesh=batch(parent,"Afterglow",cells)
    private val small=batch(parent,"Afterglow-640",smallCells).also { it.entity.enabled=false }
    private val medium=batch(parent,"Afterglow-1536",mediumCells).also { it.entity.enabled=false }
    private var visible=mesh
    private val soot=ImpactEffects(parent,resources)
    private val embers=Firelight(parent,resources)
    val fires=HullFires()
    private var limit=cells*4
    private var burstDensity=1f
    private var underwater=false
    private var cameraX=0f
    private var cameraY=0f
    private var cursor=0
    private val c=FloatArray(17){cos(.39269908f*it)}
    private val s=FloatArray(17){sin(.39269908f*it)}
    private val zero=rgba(0f,0f,0f,0f)
    private val draft=FloatArray(360*5)
    private var cycle=0
    private var clock=0f
    private var motion=0f
    private val paths=mutableMapOf<Int,Trail>()
    private val free=ArrayDeque<Trail>()
    init {
        val r=kotlin.random.Random(842)
        for(i in draft.indices) draft[i]=r.nextFloat()
    }

    private fun quad(x:Float,y:Float,z:Float,width:Float,height:Float,
                     x1:Float,y1:Float,z1:Float,w1:Float,h1:Float,a:Int,b:Int) {
        if(cursor+4>limit) return
        mesh.point(cursor++,x-width,y-height,z,a)
        mesh.point(cursor++,x+width,y+height,z,a)
        mesh.point(cursor++,x1+w1,y1+h1,z1,b)
        mesh.point(cursor++,x1-w1,y1-h1,z1,b)
    }

    private fun ray(x:Float,y:Float,z:Float,tx:Float,ty:Float,tz:Float,
                    w:Float,tip:Float,a:Int,b:Int) {
        val dx=tx*z-x*tz
        val dy=ty*z-y*tz
        val d=1f/max(.000001f,sqrt(dx*dx+dy*dy))
        quad(x,y,z,dy*d*w,-dx*d*w,tx,ty,tz,dy*d*tip,-dx*d*tip,a,b)
    }

    fun glow(x:Float,y:Float,z:Float,r:Float,inner:Int,outer:Int,ys:Float=1f) {
        if(cursor+128>limit || z>-.22f || r<.0003f || abs(x) > -z*1.6f+r || abs(y) > -z*1.6f+r) return
        for(i in 0..15) {
            val u=c[i]*r;val v=s[i]*r*ys;val p=c[i+1]*r;val q=s[i+1]*r*ys
            mesh.point(cursor++,x,y,z,inner)
            mesh.point(cursor++,x+.22f*u,y+.22f*v,z,outer)
            mesh.point(cursor++,x+.22f*p,y+.22f*q,z,outer)
            mesh.point(cursor++,x,y,z,inner)
            mesh.point(cursor++,x+.22f*u,y+.22f*v,z,outer)
            mesh.point(cursor++,x+u,y+v,z,zero)
            mesh.point(cursor++,x+p,y+q,z,zero)
            mesh.point(cursor++,x+.22f*p,y+.22f*q,z,outer)
        }
    }
    /** Octagonal falloff for small sources. Eight cells instead of two 16-cell bands. */
    private fun spark(x:Float,y:Float,z:Float,r:Float,color:Int,ys:Float=1f) {
        if(cursor+32>limit || r<.0003f || z>-.5f)return
        for(i in 0 until 16 step 2) {
            mesh.point(cursor++,x,y,z,color)
            mesh.point(cursor++,x+c[i]*r,y+s[i]*r*ys,z,zero)
            mesh.point(cursor++,x+c[i+2]*r,y+s[i+2]*r*ys,z,zero)
            mesh.point(cursor++,x,y,z,color)
        }
    }
    private fun seed(id:Int,i:Int)=draft[((id*31+i*73) and Int.MAX_VALUE)%draft.size]

    /** The central few degrees belong to the reticle. Dim low-priority light there. */
    private fun offAim(x:Float,y:Float,z:Float):Float {
        val dx=x/max(.5f,-z)-cameraX
        val dy=y/max(.5f,-z)-cameraY
        return smoothStep(.0011f,.024f,dx*dx+dy*dy)
    }
    fun flame(x:Float,y:Float,z:Float,size:Float,p:Float) {
        if(p<.002f)return
        glow(x,y,z,size,rgba(p,.58f*p,.082f*p),rgba(.212f*p,.052f*p,.007f*p))
        glow(x,y,z,size*.28f,rgba(p,.93f*p,.78f*p),rgba(.63f*p,.27f*p,.04f*p))
    }

    /**
     * A volley fans out from a common origin. Sampling at fixed time intervals gives
     * a 24 Hz replay and a 90 Hz headset the same length of incandescent ribbon.
     * The live tip follows the simulation exactly, even when a target banks.
     */
    private inner class Trail {
        private val x=FloatArray(32)
        private val y=FloatArray(32)
        private val z=FloatArray(32)
        private val stamp=FloatArray(32)
        var last=-1
        private var count=0
        private var head=0
        private var missile=false
        private var enemy=false
        private var escort=false
        private var px=0f
        private var py=0f
        private var pz=0f
        private var now=0f
        private var interval=0f
        private var lifetime=0f

        fun init(o:GameObject) {
            enemy=o.kind!=BOLT
            missile=o.kind==MISSILE
            escort=o.escortThreat
            interval=if(enemy).0225f else .0144f
            lifetime=if(enemy).62f else .435f
            count=0; head=0
            now=clock-min(o.age,.08f)
            px=o.x2; py=o.y2; pz=o.z2
            put(px,py,pz,now)
        }
        private fun put(a:Float,b:Float,d:Float,at:Float) {
            head=(head+1) and 31
            x[head]=a; y[head]=b; z[head]=d
            count=min(32,count+1)
            stamp[head]=at
        }
        fun update(o:GameObject) {
            last=cycle
            val offset=if(missile)o.size*MISSILE_NOZZLE else 0f
            val forward=cos(o.pitch)*offset
            val dx=sin(o.yaw)*forward
            val dy=-sin(o.pitch)*offset
            val dz=cos(o.yaw)*forward
            val tx=o.x+dx;val ty=o.y+dy;val tz=o.z+dz
            val elapsed=clock-now
            if(elapsed>0f) {
                var at=max(stamp[head]+interval,clock-lifetime)
                var samples=0
                while(at<clock && samples++<32) {
                    val f=((at-now)/elapsed).coerceIn(0f,1f)
                    put(px+(tx-px)*f,py+(ty-py)*f,pz+(tz-pz)*f,at)
                    at+=interval
                }
            }
            px=tx; py=ty; pz=tz; now=clock
            val depth=max(2f,-o.z)
            if(enemy) {
                val a=o.x-dx
                val b=o.y-dy
                val d=o.z-dz
                val r=min(.032f*depth,(if(missile).175f else .116f)+depth*.0031f)
                val pulse=.84f+.16f*cos(14f*o.age)
                // Incoming rounds are red with a compact white-hot leading edge.
                // Torpedoes aimed at the calf carry a second, cooler ignition plume.
                glow(a,b,d,3.9f*r,rgba(.97f,.08f,.018f),rgba(.25f*pulse,.012f,.003f))
                spark(a,b,d,r*1.38f,rgba(1f,.51f,.051f))
                spark(a,b,d+.012f,r*.55f,rgba(1f,.92f,.63f))
                if(missile) {
                    val thrust=.77f+.106f*cos(o.id+47f*o.age)+.092f*sin(o.id+27.6f*o.age)
                    val length=1.18f*thrust
                    val exhaust=if(escort)rgba(.74f,.15f,.23f) else rgba(1f,.42f,.057f)
                    spark(px,py,pz,r*1.69f,exhaust)
                    ray(px,py,pz,px+dx*length,py+dy*length,pz+dz*length,
                        .141f*o.size,.009f,exhaust,zero)
                    ray(px,py,pz,px+dx*.49f,py+dy*.49f,pz+dz*.49f,
                        .073f*o.size,.007f,rgba(1f,.79f,.28f),zero)
                }
            } else {
                val r=.018f+depth*.00384f
                glow(px,py,pz,r*4.3f,rgba(1f,.72f,.32f),rgba(.24f,.082f,.009f))
                spark(px,py,pz+.007f,1.32f*r,rgba(1f,1f,.84f))
                ray(px,py,pz,o.x2,o.y2,o.z2,r*.59f,r*.08f,rgba(1f,.87f,.52f),zero)
                if(o.age<.055f) {
                    val v=1f-o.age/.055f
                    spark(o.x2,o.y2,o.z2,.081f,rgba(v,.62f*v,.19f*v))
                }
            }
            render(1f)
        }
        fun fade():Boolean {
            val t=(clock-now)/(if(enemy).16f else .245f)
            if(t>=1f)return false
            render((1f-t)*(1f-t))
            return true
        }
        private fun render(fade:Float) {
            var tx=px; var ty=py; var tz=pz
            var lastWeight=1f
            for(i in 0 until count) {
                val k=(head-i) and 31
                val f=(1f-(clock-stamp[k])/lifetime).coerceAtLeast(0f)
                if(f==0f || cursor+8>limit) break
                val a=f*fade
                val b=a*(.27f+.73f*f)
                val w=if(enemy) .019f-tz*.00166f else .003f-tz*.00119f
                val start=w*(.13f+.87f*lastWeight)
                val end=w*(.13f+.87f*f)
                val color=if(enemy)rgba(a,a*.104f,a*.013f)
                    else rgba(a,b*.911f,b*.672f)
                val gas=if(enemy)rgba(.42f*b,.021f*b,.004f*b)
                    else rgba(.318f*b,.136f*b,.036f*b)
                ray(tx,ty,tz,x[k],y[k],z[k],start,end,color,color)
                ray(tx,ty,tz,x[k],y[k],z[k],start*4.6f,end*4.6f,gas,gas)
                if(!enemy && (k and 3)==2 && a>.12f) {
                    // Faint knots survive in the cooling vapour after the head passes.
                    spark(x[k],y[k],z[k],w*3.8f,rgba(a*.48f,a*.29f,a*.096f))
                }
                tx=x[k]; ty=y[k]; tz=z[k]
                lastWeight=f
            }
        }
    }

    private fun trail(o:GameObject) {
        paths.getOrPut(o.id) { (free.removeFirstOrNull()?:Trail()).also{it.init(o)} }.update(o)
    }
    private fun burst(o:GameObject) {
        // GameCombat expands its front in proportion to sqrt(age). Recover the
        // original diameter so all sub-bursts keep the same scale as they cool.
        val t=(1f-o.flash).coerceIn(.001f,1f)
        val diameter=o.size/sqrt(t)
        val radius=min(.53f*diameter,-o.z*.115f)
        if(radius<.01f || o.z> -2f)return
        soot.accept(o,diameter,underwater)
        val id=o.id
        val cap=burstDensity*(.7f+.3f*offAim(o.x,o.y,o.z))
        val power=cap*smoothStep(1f,.11f,t)
        val z=o.z+radius*.43f
        val major=diameter>8f
        val front=radius*sqrt(t)
        val heat=smoothStep(.35f,.01f,t)
        // Short ignition, then an irregular crown of rising, separately timed fires.
        glow(o.x,o.y,z,front*1.92f,rgba(power,.41f*power,.068f*power),
            rgba(.32f*power,.057f*power,.007f*power))
        if(heat>.01f) {
            val p=heat*cap
            spark(o.x,o.y,z,radius*(.46f+.54f*heat),rgba(p,.88f*p,.68f*p))
            if(major) spark(o.x,o.y,z,2.38f*radius,rgba(.92f*p,.54f*p,.17f*p),.051f)
        }
        val count=if(major)9 else if(diameter>2f)6 else 3
        for(i in 0 until count) {
            val delay=seed(id,i)*.29f
            val fuel=seed(id,11+i)
            val age=(t-delay)/(.38f+fuel*.31f)
            if(age !in 0f..1f)continue
            val a=i*2.4f+seed(id,22+i)*1.74f
            val r=radius*(.11f+.66f*sqrt(age))*(.57f+fuel*.48f)
            val x=o.x+r*cos(a)
            val y=o.y+r*sin(a)+radius*age*age*.51f
            val size=radius*(.19f+.47f*fuel)*smoothStep(0f,.34f,age)
            val h=power*smoothStep(1f,.2f,age)
            val amber=h*(1f-age)
            spark(x,y,z+.26f*r,size,rgba(.93f*h,.28f*amber,.031f*amber),1.3f)
            spark(x,y,z+.27f*r,size*.46f,rgba(amber,.67f*amber,.21f*amber))
        }
        // Each fragment starts on its own ray, loses speed to drag and falls.
        // Use the velocity at the current instant to orient its short streak.
        val sparks=if(major)42 else if(diameter>2f)25 else 13
        for(i in 0 until sparks) {
            val scatter=seed(id,34+i)
            val life=.48f+seed(id,77+i)*.54f
            val travel=t/life
            if(travel>=1f)continue
            val a=i*2.39996f+seed(id,122+i)*.92f
            val dx=cos(a)
            val dy=sin(a)
            val drift=seed(id,168+i)-.5f
            val range=radius*(.66f+1.82f*scatter)
            val d=range*travel*(2f-travel)
            val drop=radius*travel*travel*(if(underwater).28f else .61f)
            val x=o.x+dx*d
            val y=o.y+dy*d-drop
            val depth=z+drift*d
            val len=range*(.026f+.142f*(1f-travel))
            val width=radius*(.004f+.007f*scatter)
            val glow=cap*smoothStep(1f,.37f,travel)
            val core=rgba(glow,.73f*glow*(1f-travel),.14f*glow*(1f-travel))
            ray(x,y,depth,x-dx*len,y-dy*len+drop*.12f,depth-drift*len,width,width*.28f,core,zero)
            if(i%5==0) spark(x,y,depth,width*5.3f,rgba(.53f*glow,.14f*glow,.012f*glow))
        }
    }

    /** Fire is anchored in the wreck, independent from the flying impact front.
     *  The cooled outline is emitted through the soot pass. */
    private fun furnace(f:HullFires.Breach) {
        val life=if(f.boiler)1f else .43f+.57f*smoothStep(19f,1.4f,f.age)
        val p=f.power*life
        if(p<.007f)return
        val r=f.radius
        val b=f.basis
        val out=sign(f.u)*r
        val x=f.x+.12f*out*b.nx
        val y=f.y+.12f*out*b.ny
        val z=f.z+.12f*out*b.nz
        val a=f.phase
        val t=f.age
        val id=checkNotNull(f.mount).id
        // Burnt plate seams retain a few thin, intermittently incandescent edges.
        for(i in 0..6) {
            val j=(i*2+id) and 15
            val q=r*(.42f+.32f*seed(id,41+i))
            val u=q*c[j]
            val v=q*s[j]*.82f
            val section=.66f+seed(id,i)*.83f
            val hot=p*(.29f+.45f*seed(id,90+i))
            val start=rgba(hot,hot*.21f,hot*.026f)
            val end=rgba(hot*.61f,hot*.056f,.003f)
            val ex=u*section-.28f*v
            val ey=v*section+.42f*u
            ray(x+b.wx*u+b.ux*v,y+b.wy*u+b.uy*v,z+b.wz*u+b.uz*v,
                x+b.wx*ex+b.ux*ey,y+b.wy*ex+b.uy*ey,z+b.wz*ex+b.uz*ey,
                r*.021f,r*.007f,start,end)
        }
        // Keep the reflection dim enough to see char and shrapnel through it.
        spark(x,y,z,r*1.94f,rgba(.25f*p,.054f*p,.006f*p),.76f)
        spark(x,y-r*.17f,z,r*.97f,rgba(.95f*p,.56f*p,.129f*p),.74f)
        // Two offset, advecting fire sheets ride the local normal.
        embers.vent(f,p)
        // A few thinner tongues curl around the brightest thermals.
        val jets=if(f.boiler)4 else 2
        for(i in 0 until jets) {
            val phase=i*2.4f+a
            val wind=phase+t*(3.2f+seed(id,i+4)*2.9f)
            val root=x+r*(1.21f*((i+.5f)/jets-.5f)+.13f*cos(wind))
            val bottom=y+r*(-.32f+.18f*sin(phase))
            val pz=z+r*(.09f+.06f*i)
            val width=r*(.069f+.11f*seed(id,i+6))
            val rise=r*(.79f+.98f*seed(id,20+i)+.39f*sin(wind)+.19f*cos(2.34f*wind))
            val lean=r*(.69f*b.wx-.24f+.33f*cos(phase)+.35f*sin(wind*1.12f))
            val puff=(t*(.84f+seed(id,i))+.313f*i)%1f
            val energy=p*smoothStep(0f,.24f,puff)*smoothStep(1f,.21f,puff)
            spark(root+lean*puff,bottom+rise*puff,pz,width*(1.47f-.59f*puff),
                rgba(.31f*energy,.081f*energy,.013f*energy),.94f)
            var px=root
            var py=bottom-.36f*r
            var w=width*.49f
            var color=zero
            for(k in 0..3) {
                val q=k/3f
                val tx=root+lean*q*q+r*q*.17f*sin(wind-3.7f*q)
                val ty=bottom+q*rise
                val endWidth=(1f-q)*width*(1.04f+.36f*cos(wind-4f*q))
                val h=(1f-q)*p*(.69f+.32f*cos(wind-4.2f*q))
                val end=rgba(h,.44f*h*(1f-q),.072f*h)
                if(cursor+8>limit)return
                mesh.point(cursor++,px-w,py,pz,zero)
                mesh.point(cursor++,px,py,pz,color)
                mesh.point(cursor++,tx,ty,pz,end)
                mesh.point(cursor++,tx-endWidth,ty,pz,zero)
                mesh.point(cursor++,px,py,pz,color)
                mesh.point(cursor++,px+w,py,pz,zero)
                mesh.point(cursor++,tx+endWidth,ty,pz,zero)
                mesh.point(cursor++,tx,ty,pz,end)
                px=tx; py=ty; w=endWidth; color=end
            }
        }
        // Tiny bright fragments travel outwards on short ballistic paths.
        for(i in 0..6) {
            val u=(t*(.66f+.75f*seed(id,54+i))+i*.247f)%1f
            val dx=r*(seed(id,61+i)-.74f)*3.68f
            val dy=r*(seed(id,72+i)-.27f)*3.05f
            val speed=1f-.47f*u
            val px=x+u*dx*speed
            val py=y+u*(dy-.91f*r*u)
            val pz=z+r*(.12f+.81f*u)
            val fume=p*smoothStep(1f,.21f,u)*smoothStep(0f,.14f,u)
            ray(px,py,pz,px-dx*.08f*speed,py-(dy-1.82f*r*u)*.08f,pz-.032f*r,
                r*.021f,r*.003f,rgba(fume,.61f*fume,.097f*fume),zero)
        }
    }

    private fun debris(o:GameObject) {
        // A hot broken edge goes dull long before the body of the shard falls.
        val p=smoothStep(1.05f,0f,o.age)*burstDensity
        if(p<.025f)return
        val h=min(o.size,-o.z*.035f)
        // The cut steel on both wreck models is at (.385, 0, .025).
        // Transform the actual joint, clipping the spark's extent only.
        val a=.385f*cos(o.roll)
        val b=.385f*sin(o.roll)
        val c=cos(o.pitch)
        val s=sin(o.pitch)
        val x=o.x+o.size*a
        val y=o.y+o.size*(b*c-.025f*s)
        val z=o.z+o.size*(b*s+.025f*c)
        spark(x,y,z,h*(.34f+o.flash),rgba(.84f*p,p*p*.34f,.047f*p))
        val tail=h*(.4f+o.age*1.6f)
        ray(x,y,z,x-.42f*tail,y+tail,z-.3f*tail,h*.1f,.001f,
            rgba(p,.22f*p,.014f*p),zero)
    }

    private fun hit(o:GameObject) {
        val p=o.flash
        if(p<.04f || !o.targetable)return
        val size=min(o.size,-o.z*.084f)
        val x=o.x+.14f*size*sin(o.id*1.37f)
        val y=o.y+.17f*size
        val z=o.z+o.size*.51f
        spark(x,y,z,size*.31f,rgba(p,.72f*p,.39f*p))
        for(i in 0..6) {
            val a=seed(o.id,i)*6.2831853f
            val r=size*(1f-p)*(.25f+.62f*seed(o.id,i+7))
            val dx=cos(a)
            val dy=sin(a)
            ray(x+r*dx,y+r*dy,z,x+r*dx*.55f,y+r*dy*.55f,z-.07f*r,
                .012f*size,.003f*size,rgba(p,.45f*p,.093f*p),zero)
        }
    }

    /** Broken shafts originate behind the solar engine, so its opaque silhouette
     * cuts the light off between the vanes. No outline is drawn in front of it. */
    private fun corona(o:GameObject) {
        val r=o.size*.5f
        if(r<1f)return
        val yaw=cos(o.yaw); val sy=sin(o.yaw)
        val pitch=cos(o.pitch); val sp=sin(o.pitch)
        val x=o.x-sy*pitch*r*.35f
        val y=o.y+sp*r*.35f
        val z=o.z-yaw*pitch*r*.35f
        val energy=smoothStep(.12f,.32f,r/-o.z)
        if(energy<=.002f)return
        for(i in 0..55) {
            val a=i*2.39996f+o.roll+.35f*o.trail
            val u=cos(a);val v=sin(a)
            val dx=(yaw*u+sy*sp*v)*r
            val dy=pitch*v*r
            val dz=(yaw*sp*v-sy*u)*r
            val length=1.067f+.683f*draft[42+i]
            val width=r*(.013f+.048f*draft[i])
            val p=energy*(.039f+.029f*sin(1.25f*clock+i))*(.78f+.21f*v)
            val ax=x+.77f*dx; val ay=y+.77f*dy; val az=z+.77f*dz
            val bx=x+length*dx; val by=y+length*dy; val bz=z+length*dz
            // Two triangular falloffs meet along the centre. Do not paint
            // the previous hard-edged strips over the blue eclipse sky.
            val hx=(bx*az-ax*bz); val hy=(by*az-ay*bz)
            val scale=width/max(.0001f,sqrt(hx*hx+hy*hy))
            for(side in -1..1 step 2) {
                if(cursor+4>limit)return
                val wx=hy*scale*side; val wy=-hx*scale*side
                mesh.point(cursor++,ax,ay,az,rgba(p,.63f*p,.238f*p))
                mesh.point(cursor++,ax+wx,ay+wy,az,zero)
                mesh.point(cursor++,bx+1.86f*wx,by+1.86f*wy,bz,zero)
                mesh.point(cursor++,bx,by,bz,zero)
            }
        }
    }
    // Smooth radial extinction and discrete rain bands inside the cone.
    // Begin at the lamp cage on the near gallery (foundry.fixtures).
    private val lobe=floatArrayOf(.0f,.167f,.42f,.734f,1f)
    private val fringe=floatArrayOf(1f,.874f,.512f,.147f,0f)
    private fun searchLights(ship:GameObject) {
        val t=clock
        val r=ship.size*.5f
        val sy=sin(ship.yaw);val cy=cos(ship.yaw)
        val sr=sin(ship.roll);val cr=cos(ship.roll)
        val sp=sin(ship.pitch);val cp=cos(ship.pitch)
        val dot=ship.z*sy-ship.x*cy
        val toward=sign(dot)
        val front=smoothStep(.07f,.52f,abs(dot)/max(1f,hypot(ship.x,ship.z)))
        if(front<.01f)return
        for(i in -1..1 step 2) {
            val gallery=toward*if(i<0).135f else .168f
            val a=gallery*cr-.083f*sr
            val b=gallery*sr+.083f*cr
            val dz=.635f*i
            val x=ship.x+(a*cy+(cp*dz+b*sp)*sy)*r
            val y=ship.y+(b*cp-dz*sp)*r
            val z=ship.z+((cp*dz+b*sp)*cy-a*sy)*r
            if(z> -4f)continue
            val angle=i*.98f+sin(t*1.24f+i*1.1f)*.5f
            val dx=sin(angle)*r*.585f
            val dy=-cos(angle)*r*.59f
            val reach=min(-3f-z,.587f*r)
            val hx=dx*z-x*reach
            val hy=dy*z-y*reach
            val inv=1f/max(.001f,hypot(hx,hy))
            val nx=hy*inv
            val ny=-hx*inv
            val lit=front*(.745f+.17f*sin(t*1.6f+i))
            flame(x,y,z+.024f*r,.069f*r,lit)
            if(cursor+10*8*4>limit)continue
            var last=.0f
            var heat=lit*.51f
            for(k in 1..10) {
                val f=k*.1f
                val u=f*z/(z+reach*(1f-f))
                val falter=.91f+.106f*cos(31f*u+t*2.61f)+.109f*sin(18f*u-3.4f*t+i)
                val hot=lit*.51f*falter*smoothStep(1f,.31f,u)/(1f+6.7f*u)*
                    (.39f+.61f*offAim(x+u*dx,y+u*dy,z+u*reach))
                val width=r*(.013f+.132f*last)
                val next=r*(.013f+.132f*u)
                val ax=x+dx*last; val ay=y+dy*last; val az=z+reach*last
                val bx=x+dx*u; val by=y+dy*u; val bz=z+reach*u
                for(side in -1..1 step 2) {
                    val sx=nx*side;val dy2=ny*side
                    for(j in 1..4) {
                        val a0=lobe[j-1]*width;val a1=lobe[j]*width
                        val b0=lobe[j-1]*next;val b1=lobe[j]*next
                        mesh.point(cursor++,ax+sx*a0,ay+dy2*a0,az,beamTint(heat*fringe[j-1]))
                        mesh.point(cursor++,ax+sx*a1,ay+dy2*a1,az,beamTint(heat*fringe[j]))
                        mesh.point(cursor++,bx+sx*b1,by+dy2*b1,bz,beamTint(hot*fringe[j]))
                        mesh.point(cursor++,bx+sx*b0,by+dy2*b0,bz,beamTint(hot*fringe[j-1]))
                    }
                }
                last=u
                heat=hot
            }
        }
    }
    private fun beamTint(q:Float)=rgba(q,.758f*q,.389f*q)

    /** A warning draws a thread over the actual collision segment. The
     * discharge stays inside the same corridor, including its two endpoints. */
    private fun beam(o:GameObject) {
        val line=o.slot/8
        val hot=o.trail
        val charge=o.flash
        val hueR=when(line) { 0->.23f;1->.74f;else->1f }
        val hueG=when(line) { 0->.94f;1->.47f;2->.76f;else->.28f }
        val hueB=when(line) { 0,1->1f;2->.29f;else->.06f }
        fun plasma(amount:Float)=rgba(amount*hueR,amount*hueG,amount*hueB)
        val power=.04f+.18f*charge+hot*.71f
        val width=o.size*(.04f+.26f*hot)
        val burn=plasma(power)
        val plume=plasma(.19f*power)
        val core=rgba(power,power,power)
        glow(o.x,o.y,o.z+.16f,o.size*(1.3f+2*charge+hot),core,burn)
        if(hot>.04f) {
            glow(o.x2,o.y2,o.z2,width*2.45f,core,plume)
            // A few sparks peel off along the outside of the sweep.
            for(j in 0..5) {
                val t=(clock*1.26f+seed(o.id,j))%1f
                val a=6.2831853f*seed(o.id,j+11)
                val l=width*t*(1.21f+2.43f*seed(o.id,j+16))
                val x=o.x2+l*cos(a); val y=o.y2+l*sin(a)-.71f*l*t
                val r=width*(1f-t)
                val zz=o.z2-.28f*l
                ray(x,y,zz,x+.64f*r*cos(a),y+.64f*r*(sin(a)-t),zz-.08f*r,
                    .043f*r,.003f,plasma((1f-t)*hot),zero)
            }
        }
        // One shared normal in projected space makes adjacent spans meet
        // without mitre gaps. Inverse depth spacing adds samples near the
        // player where an evenly spaced 3D beam ended in a flat rectangle.
        val hx=o.x2*o.z-o.x*o.z2
        val hy=o.y2*o.z-o.y*o.z2
        val scale=1f/max(.0001f,sqrt(hx*hx+hy*hy))
        val nx=hy*scale; val ny=-hx*scale
        val thread=rgba(power*(.61f+.39f*hueR),power*(.61f+.39f*hueG),power*(.61f+.39f*hueB))
        var x=o.x; var y=o.y; var z=o.z
        var half=width
        for(i in 1..24) {
            if(cursor+32>limit)return
            val f=i/24f
            val u=if(i==24)1f else f*o.z/(o.z2+(o.z-o.z2)*f)
            val j=i+o.id*7f
            val jitter=sin(3.14159265f*f)*width*(.28f*(1-hot)+.13f)
            val tx=o.x+(o.x2-o.x)*u+jitter*sin(j*4.6f+clock*37f)
            val ty=o.y+(o.y2-o.y)*u+jitter*cos(j*8.9f-clock*42f)
            val tz=o.z+(o.z2-o.z)*u
            val w=width*(1f-.77f*smoothStep(.89f,1f,f))*(.93f+.07f*cos(i*1.25f-25f*clock))
            for(side in -1..1 step 2) {
                val sx=nx*side; val sy=ny*side
                var last=0f
                var colour=core
                for(layer in 0..3) {
                    val r=when(layer) { 0->.167f;1->.41f;2->.953f;else->2.15f }
                    val tint=when(layer) { 0->thread;1->burn;2->plume;else->zero }
                    mesh.point(cursor++,x+sx*half*last,y+sy*half*last,z,colour)
                    mesh.point(cursor++,x+sx*half*r,y+sy*half*r,z,tint)
                    mesh.point(cursor++,tx+sx*w*r,ty+sy*w*r,tz,tint)
                    mesh.point(cursor++,tx+sx*w*last,ty+sy*w*last,tz,colour)
                    last=r;colour=tint
                }
            }
            x=tx; y=ty; z=tz; half=w
        }
    }
    fun vapor(tip:com.pico.spatial.core.math.Vector3,wake:GameObject) {
        val value=wake.trail*.38f
        val w=wake.size*.73f
        val dx=wake.x2-wake.x;val dy=wake.y2-wake.y;val dz=wake.z2-wake.z
        val end=min(-1.1f,tip.z+dz)
        val start=rgba(value*.6f,value*.78f,value)
        val half=rgba(value*.25f,value*.33f,value*.51f)
        val tx=tip.x+dx*.29f
        val ty=tip.y+dy*.4f
        val tz=.5f*(tip.z+end)
        ray(tip.x,tip.y,tip.z,tx,ty,tz,w*.2f,w*.83f,start,half)
        ray(tx,ty,tz,tip.x+dx,tip.y+dy,end,w*.83f,w*1.7f,half,zero)
    }

    fun begin(g:Game,dt:Float) {
        cursor=0
        cycle++
        clock+=dt
        limit=cells*4
        underwater=g.time in 1200f..<1550f && !g.menu
        cameraX=g.aimX*Game.SLOPE_X
        cameraY=g.aimY*Game.SLOPE_Y
        soot.advance(dt)
        var bursts=0
        var hull:GameObject?=null
        var bow:GameObject?=null
        var stern:GameObject?=null
        // If many objects break on the same frame, spend the mesh budget on
        // dangers and the player's real firing paths before cosmetic fragments.
        for(o in g.objects) {
            if(o.age<0f)continue
            when(o.kind) {
                MISSILE,FIREBALL -> trail(o)
                BEAM -> beam(o)
                BURST -> bursts++
                SHIP -> if(o.slot<2)hull=o
                BOW -> bow=o
                STERN -> stern=o
                else -> Unit
            }
        }
        for(o in g.objects) {
            if(o.age<0f)continue
            if(o.flash>0f && o.targetable)hit(o)
            when(o.kind) {
                BOLT -> trail(o)
                DRAGON -> if(g.lockCount>0) {
                    val power=g.charge*(.72f+.21f*cos(clock*12f))
                    spark(o.x,o.y+.14f,o.z-.21f,.054f+.042f*g.charge,
                        rgba(.88f*power,.48f*power,.18f*power))
                }
                WAKE -> {
                    if(o.slot<=1 || o.trail<=0f)continue
                    val p=o.trail
                    ray(o.x,o.y,o.z,o.x2,o.y2,o.z2,o.size*.8f,o.size*.1f,rgba(.52f*p,.68f*p,.88f*p),zero)
                    // The game puts the glint just outside the cornea or the calf.
                    // An extra Z-only offset would pull it off the gaze ray.
                    if(o.slot==3) glow(o.x,o.y,o.z,o.size*13,rgba(.32f*p,.75f*p,.92f*p),
                        rgba(.037f*p,.114f*p,.17f*p))
                }
                SHIP -> if(o.slot==1) searchLights(o)
                CORE,COVER,TURRET,ANCHOR -> if(o.targetable || o.kind==CORE) {
                    val p=if(o.kind==CORE) .84f else .33f
                    val w=p*(1f+.34f*sin(o.id+clock*6f))+.47f*o.flash
                    val r=min(o.size*.72f,-o.z*.071f)
                    o.atEmitter { x,y,z ->
                        glow(x,y,z+.004f*o.size,r,rgba(w,.15f*w,.021f*w),rgba(.31f*w,.049f*w,.004f*w))
                    }
                }
                ECLIPSE -> corona(o)
                BOW,STERN -> {
                    for(i in 0..3) {
                        val x=o.x+o.size*.042f*sin(23f*i)
                        val y=o.y+o.size*(.08f*i+.03f*sin(9f*clock+i))
                        flame(x,y,o.z+.06f*o.size,o.size*(.122f+.037f*cos(clock*13+i*3f)),.92f)
                    }
                }
                else -> Unit
            }
        }
        limit=(cells-520)*4
        burstDensity=1f/sqrt(max(1f,.64f*bursts))
        if(bursts>0)for(o in g.objects)if(o.kind==BURST)burst(o)
        val iter=paths.values.iterator()
        while(iter.hasNext()) {
            val trail=iter.next()
            if(trail.last!=cycle && !trail.fade()) { iter.remove(); free.add(trail) }
        }
        for(o in g.objects)if(o.kind==DEBRIS)debris(o)
        fires.update(g,hull,bow,stern)
        embers.begin()
        for(i in 0 until fires.count) {
            val f=fires.breaches[i]
            if(f.opacity>.01f)furnace(f)
        }
        limit=cells*4
        soot.flush(g,fires)
        embers.end()
    }
    private enum class Air { FROST, WATER, ASH, SUN, STARS }

    /** A broken specular crescent and a weaker glimpse of the opposite rim.
     * Leave the interior clear so the small bubbles never look like aim markers. */
    private fun bubble(x:Float,y:Float,z:Float,r:Float,p:Float) {
        val light=rgba(.61f*p,.96f*p,p)
        val rim=rgba(.08f*p,.37f*p,.47f*p)
        val w=.13f*r
        ray(x-.87f*r,y+.17f*r,z,x-.45f*r,y+.69f*r,z,.02f*r,w,rim,light)
        ray(x-.45f*r,y+.69f*r,z,x+.43f*r,y+.71f*r,z,w,.04f*r,light,rim)
        ray(x+.91f*r,y-.06f*r,z,x+.32f*r,y-.67f*r,z,w,w*.41f,rim,zero)
        ray(x-.68f*r,y-.54f*r,z,x+.33f*r,y-.7f*r,z,w*.46f,w,rim,rim)
    }

    /** World-space flakes drift at different depths. Blend fields at the cuts
     * rather than changing every particle's direction and colour on one frame. */
    private fun field(air:Air,amount:Float,wind:Float,g:Game) {
        if(amount<.012f)return
        val count=when(air) {
            Air.FROST -> 285
            Air.WATER -> 238
            Air.ASH -> 252
            Air.SUN -> 184
            Air.STARS -> 244
        }
        val speed=when(air) {
            Air.WATER -> .29f
            Air.SUN -> .45f
            Air.STARS -> .83f
            else -> .62f
        }
        for(i in 0 until count) {
            val j=i*5
            val scale=draft[j+3]
            val drift=draft[j+4]
            val phase=clock*(.78f+drift)+i*3.19f
            val z=-27f+(24f*draft[j]+motion*speed*(.53f+.57f*drift))%24f
            val lane=(draft[j+1]-.5f)*32f
            val start=22f*draft[j+2]
            val rawX:Float
            val y:Float
            when(air) {
                Air.FROST -> {
                    rawX=lane+1.8f*sin(.56f*phase)+.32f*cos(1.65f*phase)
                    y=11f-(start+clock*(.61f+1.3f*scale))%22f
                }
                Air.WATER -> {
                    rawX=lane+.59f*cos(.69f*phase)+.12f*sin(1.6f*phase)
                    y=-11f+(start+clock*(.28f+1.21f*scale))%22f
                }
                Air.ASH -> {
                    val spark=i%3!=0
                    rawX=lane+1.36f*sin(.83f*phase)+.32f*cos(1.64f*phase)
                    y=if(spark)-11f+(start+clock*(1.4f+3.6f*scale))%22f
                        else 11f-(start+clock*(.4f+1.2f*scale))%22f
                }
                Air.SUN -> {
                    rawX=-16f+(lane+16f+clock*(.6f+.97f*drift))%32f
                    y=11f-(start+.27f*clock)%22f+.39f*sin(phase*.39f)
                }
                Air.STARS -> {
                    rawX=lane+.33f*cos(.26f*phase)
                    y=start-11f+.39f*sin(.32f*phase)
                }
            }
            val x=rawX+g.curveOffset(-z)*.5f
            val turnSlant=.20f*g.courseTurn
            if(abs(x)>-z*1.25f || abs(y)>-z*1.19f)continue
            val edge=smoothStep(-27f,-21f,z)*smoothStep(-3f,-7f,z)*
                smoothStep(10.5f,8f,abs(y))*smoothStep(15f,12f,abs(x))
            val p=amount*edge*(.14f+.86f*offAim(x,y,z))
            if(p<.015f)continue
            val r=min(.0036f*-z,.007f+.024f*scale)
            when(air) {
                Air.FROST -> {
                    val facet=sin(3.81f*phase)
                    val h=p*(.23f+.58f*facet*facet)
                    val white=rgba(.69f*h,.94f*h,h)
                    val w=r*(.33f+.67f*abs(facet))
                    quad(x,y,z,w*.68f,w*facet*.42f,x+.22f*r,y+1.29f*r,z,0f,0f,white,zero)
                    if(i%4==0 || wind>.32f)ray(x,y,z,x-.046f+turnSlant,y+.06f,z-.23f-wind*.67f,
                        r*.31f,r*.03f,white,zero)
                }
                Air.WATER -> {
                    val h=p*(.44f+.17f*sin(phase))
                    if(i%5==0) {
                        val size=min(-z*.0061f,2.25f*r)
                        bubble(x,y,z,size,h)
                        if(i%15==0)bubble(x+1.41f*size,y-2.5f*size,z-.08f,size*.47f,h*.77f)
                    } else {
                        quad(x,y,z,r*.69f,0f,x,y+1.73f*r,z,r*.41f,0f,rgba(.22f*h,.71f*h,h),zero)
                    }
                }
                Air.ASH -> if(i%3==0) {
                    val h=.11f*p
                    quad(x,y,z,r*.74f,0f,x+.47f*r,y+r,z,r*.13f,r*.51f,rgba(h,h*.84f,h*.77f),zero)
                } else {
                    val h=p*(.55f+.37f*sin(phase*2.3f))
                    ray(x,y,z,x-.046f*cos(.83f*phase)+turnSlant,y-.072f-.13f*scale,z-.19f,
                        .58f*r,.08f*r,rgba(h,.48f*h,.068f*h),zero)
                    if(i%7==1)spark(x,y,z,r*2.39f,rgba(.39f*h,.099f*h,.006f*h))
                }
                Air.SUN -> {
                    val h=p*(.26f+.18f*sin(3f*phase))
                    val dust=rgba(h,.69f*h,.32f*h)
                    ray(x,y,z,x-.057f+turnSlant,y+.017f,z-.14f,r*.46f,r*.19f,dust,zero)
                    if(i%8==0)spark(x,y,z,r*2.27f,dust)
                }
                Air.STARS -> {
                    val shine=.5f+.48f*sin(phase*2.1f)
                    val h=p*(.24f+.73f*shine)
                    val tint=if(i%5==0)rgba(h,.8f*h,.5f*h) else rgba(.56f*h,.77f*h,h)
                    ray(x,y,z,x+.007f+turnSlant,y-.018f,z-.26f-.67f*drift,.45f*r,.04f*r,tint,zero)
                    if(i%8==0) {
                        val span=r*(1f+3.9f*shine)
                        spark(x,y,z,span,tint,.18f)
                        spark(x,y,z,span*.19f,tint,3.3f)
                    }
                }
            }
        }
    }

    // A closer second plane of silver rain. Different fall speeds and
    // parallax separate it from the distant squall. Always outside 2.8 m,
    // and last in the batch so combat can reclaim the entire budget.
    private fun showers(g:Game,bolt:Float) {
        val rain=g.storm
        if(rain<.025f || cursor+4>limit)return
        val sweep=.182f+.047f*sin(clock*.63f)+.16f*g.courseTurn
        val light=rain*(.75f+.39f*g.eyePass+.59f*bolt)
        for(i in 0 until 223) {
            if(cursor+4>limit)break
            val at=i*5
            val speed=draft[at+2]
            val u=(draft[at+1]+clock*(.56f+.32f*speed))%1f
            val distance=3.36f+6.43f*((draft[at+3]+motion*.047f)%1f)
            val y=9f-18f*u
            val x=(draft[at+4]-.5f)*15.6f+sweep*y
            if(abs(y)>distance*1.17f || abs(x)>distance*1.21f)continue
            val z=-distance
            val edge=smoothStep(3.36f,4.63f,distance)*smoothStep(9.79f,8.44f,distance)
            val e=edge*offAim(x,y,z)*light*(.047f+.13f*draft[at])
            if(e<.007f)continue
            val span=(.24f+.31f*speed)
            val w=(.00045f+.00038f*draft[at])*distance
            ray(x,y,z,x+span*sweep,y+span,z-span*(.35f+.39f*g.dive),
                w,w*.18f,rgba(e*.71f,e*.899f,e),zero)
        }
    }

    private val spray=KunSpray()

    private fun jet(w:GameObject,age:Float,cool:Float) {
        spray.set(w)
        for(i in 0 until KunSpray.COUNT) {
            if(cursor+4>limit)break
            if(!spray.sample(i,age))continue
            val x=spray.x
            val y=spray.y
            val z=spray.z
            if(z> -8f || abs(x)> -z*1.26f || abs(y)> -z*1.26f)continue
            val radius=spray.radius
            val h=spray.glint*(.42f+.58f*offAim(x,y,z))*smoothStep(8f,24f,-z)
            if(h<.006f)continue
            val r=h*(.94f-.44f*cool)
            val g=h*(.79f+.07f*cool)
            val b=h*(.632f+.368f*cool)
            // Fast jets streak. As each glint crests it becomes a short bead.
            val length=.028f+radius*.078f
            ray(x,y,z,x-spray.vx*length,y-spray.vy*length-1.33f*radius,z-spray.vz*length,
                radius,.19f*radius,rgba(r,g,b),zero)
            if(i%8<2)spark(x,y,z,3.31f*radius,rgba(.36f*r,.36f*g,.36f*b))
        }
    }

    fun weather(g:Game,dt:Float,bolt:Float) {
        val t=g.time
        val night=1-g.dawn
        val rain=g.storm
        val wind=g.dive
        val moving=g.phase!=GamePhase.TITLE && t>24f
        motion+=dt*(if(moving) g.speed else .09f)
        if(!g.menu) {
            val age=GameKun.breath(t)
            if(age>=0f)for(w in g.objects) {
                if(w.kind==WHALE && w.slot==0 && w.age>=0f) {
                    jet(w,age,if(t>=997f)1f else rain)
                    break
                }
            }
        }
        if(!g.menu && t>=997f) {
            val water=smoothStep(1198f,1202f,t)
            val ash=smoothStep(1548f,1552f,t)
            val sun=smoothStep(1768f,1772f,t)
            val stars=smoothStep(2028f,2032f,t)
            field(Air.FROST,smoothStep(997f,1002f,t)-water,wind,g)
            field(Air.WATER,water-ash,wind,g)
            field(Air.ASH,ash-sun,wind,g)
            field(Air.SUN,sun-stars,wind,g)
            field(Air.STARS,stars,wind,g)
            return
        }
        val dust=if(moving) 125 else 44
        val turnSlant=.26f*g.courseTurn
        for(i in 0 until (dust+235*rain).toInt()) {
            val j=i*5
            val z=-22f+(draft[j]*20+(if(moving) motion*(.53f+.47f*draft[j+1]) else 0f))%20f
            val x=(draft[j+1]-.5f)*31f+.37f*sin(.65f*clock+i*83f)+if(moving) g.curveOffset(-z)*.6f else 0f
            val drops=i>=dust
            val y=if(drops) 11f-(draft[j+2]*24f+clock*(8f+9f*draft[j+3]))%24f
                else (draft[j+2]-.5f)*17f+.21f*cos(clock*.45f+i)
            if(abs(x)>-z*1.32f || abs(y)>-z*1.32f)continue
            val strength=smoothStep(-22f,-17f,z)*smoothStep(-2f,-6f,z)
            if(drops) {
                val w=.0059f*(-z*.084f)
                val p=rain*strength*(.055f+draft[j+4]*.18f)
                ray(x,y,z,x+.13f+.22f*g.courseTurn,y+.58f,z-.32f,w,w*.34f,rgba(p*.65f,p*.83f,p),zero)
            } else {
                val r=.005f+.017f*draft[j+3]
                val h=strength*(.14f+.74f*night+.68f*wind)*(.66f+.26f*sin(i+clock*2f))
                if(moving) ray(x,y,z,x+.009f+turnSlant,y+.027f,z-.35f-wind*2.01f,r*.47f,r*.14f,
                    rgba(h,h*(.81f+rain*.17f),h*(.41f+rain*.59f)),zero)
                else quad(x,y,z,r,0f,x,y+r*2,z,r,0f,rgba(h,h*.61f,.25f*h),zero)
            }
        }
        if(t in 483f..494f){
            val p=smoothStep(483f,488.4f,t)*smoothStep(494f,489.75f,t)
            glow(0f,-2.1f,-9.5f,5.7f,rgba(.106f*p,.48f*p,.61f*p),rgba(.026f*p,.184f*p,.267f*p))
            if(t in 488.41f..492.41f)bowSpray(t)
        }
        if(moving)showers(g,bolt)
    }
    /** Fine backlit spray peeled off the near lip of the whale. World
     * positions follow the same ballistic arc at any display refresh. */
    private fun bowSpray(t:Float) {
        for(i in 0 until 214) {
            val id=719+i
            val time=t-488.41f-1.99f*seed(id,0)
            val life=.86f+1.11f*seed(id,1)
            if(time<=0f || time>=life)continue
            val s=if(i%2==0)1f else -1f
            val depth=16f+9f*seed(id,2)
            val x0=3.4f+7.23f*seed(id,0)
            val y0=-10f+13.1f*seed(id,0)
            val vx=s*(3f+10.4f*seed(id,3))
            val vy=7.9f+10.1f*seed(id,4)
            val vz=1.1f+3.81f*seed(id,5)
            val x=x0*s+vx*time
            val y=y0+(vy-6.85f*time)*time
            val z=-depth+vz*time
            val a=smoothStep(0f,.12f,time)*smoothStep(life,.48f*life,time)
            val h=(.29f+.68f*seed(id,6))*a
            val delay=.024f+.032f*seed(id,7)
            val radius=.011f+.027f*seed(id,8)
            if(abs(x)>-z*1.16f || abs(y)>-z*1.16f)continue
            ray(x,y,z,x-vx*delay,y-(vy-13.7f*time)*delay,z-vz*delay,radius,.001f,
                rgba(.55f*h,.92f*h,h),zero)
            if(i%7==0)spark(x,y,z,radius*4.2f,rgba(.204f*h,.53f*h,.69f*h))
        }
    }

    fun flush() {
        // Grow immediately, shrink below 75% capacity to avoid repeated batch changes.
        // Every active quad survives. Only unused, transparent vertices are omitted.
        val next=when {
            cursor<=smallCells*(if(visible===small)4 else 3) -> small
            cursor<=mediumCells*(if(visible===mesh)3 else 4) -> medium
            else -> mesh
        }
        // The large staging array still feeds both smaller tiers during its own backoff.
        val accepted=next.flush {
            if(next!==mesh)next.copyPrefix(mesh,cursor)
            next.clearFrom(cursor)
        }
        // Keep the previous frame visible if the SDK cannot accept this upload.
        if(accepted && next!==visible) {
            visible.entity.enabled=false
            next.entity.enabled=true
            visible=next
        }
    }
    fun reset() {
        free.addAll(paths.values)
        paths.clear()
        clock=0f
        motion=0f
        soot.reset()
        embers.begin()
        embers.end()
        fires.reset()
    }
}
