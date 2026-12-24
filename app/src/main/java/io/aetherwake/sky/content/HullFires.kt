package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GameObject
import kotlin.math.*

/** One fighting hull at a time. A guide slot may be reused on the far broadside,
 *  so remember the actual actor and the last live attachment, never the slot.
 *  Only Game.hit changes an armed mount to an expired zero-HP tombstone.
 *  A salvo, a scripted blast, loss of targetability or leaving frame cannot do it. */
internal class HullFires {
    class Basis {
        var nx=0f; var ny=0f; var nz=0f // local +X
        var ux=0f; var uy=0f; var uz=0f // up
        var wx=0f; var wy=0f; var wz=0f // stern
        fun set(ship:GameObject) {
            val c=cos(ship.yaw); val s=sin(ship.yaw)
            val cp=cos(ship.pitch); val sp=sin(ship.pitch)
            val cr=cos(ship.roll); val sr=sin(ship.roll)
            nx=c*cr+s*sp*sr; ny=cp*sr; nz=c*sp*sr-s*cr
            ux=s*sp*cr-c*sr; uy=cp*cr; uz=c*sp*cr+s*sr
            wx=s*cp; wy=-sp; wz=c*cp
        }
    }

    class Breach {
        var mount:GameObject?=null
        var u=0f; var v=0f; var w=0f
        var x=0f; var y=0f; var z=0f
        var radius=0f
        var start=-1f
        var age=0f
        var opacity=0f
        var heat=0f
        var power=0f
        var phase=0f
        var boiler=false
        lateinit var basis:Basis

        fun bind(hull:GameObject,b:Basis,gun:GameObject) {
            // Transpose GameObject.attach's orthonormal Y-X-Z transform.
            val dx=gun.x-hull.x; val dy=gun.y-hull.y; val dz=gun.z-hull.z
            val k=2f/hull.size
            u=k*(dx*b.nx+dy*b.ny+dz*b.nz)
            v=k*(dx*b.ux+dy*b.uy+dz*b.uz)
            w=k*(dx*b.wx+dy*b.wy+dz*b.wz)
            mount=gun
            boiler=gun.kind==CORE
            phase=(gun.id%343)*1.713f
            radius=min(gun.size*.59f,hull.size*.041f)
        }
    }

    /** One extended patch of indirect light per half of the hull. Merge hot
     * openings by radiant area rather than jumping to a different gun each
     * time a flame flickers. The two sections can move apart after fracture. */
    class Reflection {
        var x=0f; var y=0f; var z=0f
        var flux=0f
        private var energy=0f
        fun clear() { x=0f; y=0f; z=0f; energy=0f; flux=0f }
        fun receive(f:Breach) {
            val w=f.power*f.radius*f.radius
            val out=sign(f.u)*f.radius*1.29f
            x+=w*(f.x+out*f.basis.nx)
            y+=w*(f.y+out*f.basis.ny+.29f*f.radius)
            z+=w*(f.z+out*f.basis.nz)
            energy+=w
        }
        fun resolve() {
            if(energy<.005f)return
            x/=energy; y/=energy; z/=energy
            flux=76500f*energy/(1f+energy/6f)
        }
    }
    val fore=Reflection()
    val aft=Reflection()

    // Ten starboard guns, seven port guns, four vents, one furnace.
    val breaches=Array(22){Breach()}
    var count=0
        private set
    private val first=Basis()
    private val second=Basis()
    private var hullId=-1
    private var lightId=-1
    private var stamp=-1f
    // Single candidate for the existing reflection light, in flight metres.
    var power=0f
        private set
    var x=0f
        private set
    var y=0f
        private set
    var z=0f
        private set

    fun reset() {
        for(i in 0 until count)with(breaches[i]) { mount=null;start=-1f;opacity=0f }
        fore.clear(); aft.clear()
        count=0; hullId=-1; lightId=-1; power=0f; stamp=-1f
    }

    fun update(g:Game,hull:GameObject?,bow:GameObject?,stern:GameObject?) {
        if(g.menu || (hull==null && (bow==null || stern==null))) {
            if(count!=0)reset()
            return
        }
        if(g.time<stamp || hull!=null && hull.id!=hullId)reset()
        stamp=g.time
        if(hull!=null) {
            hullId=hull.id
            first.set(hull)
            for(j in g.objects.indices) {
                val gun=g.objects[j]
                if(gun.kind!=TURRET && gun.kind!=CORE || gun.maxHp==0 || gun.expired)continue
                var i=0
                while(i<count && breaches[i].mount!==gun)i++
                if(i==count) {
                    if(i==breaches.size)continue
                    count++
                }
                breaches[i].bind(hull,first,gun)
            }
        } else {
            if(count==0)return
            first.set(checkNotNull(bow))
            second.set(checkNotNull(stern))
        }
        fore.clear(); aft.clear()
        var best=0f
        var next=-1
        power=0f
        for(i in 0 until count) {
            val f=breaches[i]
            val gun=checkNotNull(f.mount)
            f.opacity=0f
            // Game.frame already removed a destroyed mount from g.objects.
            // A stored reference still carries the real HP, including across substeps.
            if(f.start<0f) {
                if(!gun.expired || gun.hp!=0)continue
                f.start=g.time
            }
            // foundry.fracture uses local z=0 and keeps the parent pivot.
            val rear=hull==null && f.w>0f
            val host=hull ?: (if(rear)stern else bow) ?: continue
            val b=if(rear)second else first
            f.basis=b
            val r=host.size*.5f
            f.x=host.x+r*(f.u*b.nx+f.v*b.ux+f.w*b.wx)
            f.y=host.y+r*(f.u*b.ny+f.v*b.uy+f.w*b.wy)
            f.z=host.z+r*(f.u*b.nz+f.v*b.uz+f.w*b.wz)
            f.age=max(0f,g.time-f.start)
            if(f.z> -4f || abs(f.x)>-f.z*1.55f || abs(f.y)>-f.z*1.55f)continue
            val normal=sign(f.u)
            val facing=-normal*(b.nx*f.x+b.ny*f.y+b.nz*f.z)/sqrt(f.x*f.x+f.y*f.y+f.z*f.z)
            var alpha=smoothStep(.09f,.49f,facing)*smoothStep(.04f,.49f,f.age)
            if(hull==null)alpha*=smoothStep(4.5f,1.25f,host.age)
            if(alpha<.01f)continue
            // Suppress old marks where the next battery presents a live mount.
            for(j in g.objects.indices) {
                val target=g.objects[j]
                if(!target.targetable || target.z>=-1f)continue
                val k=f.z/target.z
                val dx=target.x*k-f.x; val dy=target.y*k-f.y
                val clear=target.size*.52f*k+f.radius*.54f
                alpha=min(alpha,smoothStep(clear*clear,3f*clear*clear,dx*dx+dy*dy))
            }
            if(alpha<.01f)continue
            val dx=f.x/-f.z-g.aimX*Game.SLOPE_X; val dy=f.y/-f.z-g.aimY*Game.SLOPE_Y
            val aim=.32f+.68f*smoothStep(.0012f,.014f,dx*dx+dy*dy)
            f.opacity=alpha
            val seconds=if(f.boiler)45f else 18f+4f*sin(f.phase)
            f.heat=smoothStep(seconds*1.8f,seconds*.35f,f.age)
            val flicker=.87f+.08f*sin(f.phase+9.7f*f.age)+.05f*cos(f.phase*.7f+16f*f.age)
            f.power=alpha*aim*f.heat*flicker
            if(f.w>0f)aft.receive(f) else fore.receive(f)
            val score=f.power*(if(gun.id==lightId)1.34f else 1f)*(if(f.boiler)1.64f else 1f)
            if(score>max(.02f,best)) {
                best=score
                next=gun.id
                power=f.power
                val d=normal*f.radius*.64f
                x=f.x+b.nx*d; y=f.y+b.ny*d+.13f*f.radius; z=f.z+b.nz*d
            }
        }
        fore.resolve(); aft.resolve()
        lightId=next
    }
}
