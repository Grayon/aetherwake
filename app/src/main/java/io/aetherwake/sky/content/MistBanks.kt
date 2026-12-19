package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKun
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameObject
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * One textured transparent batch across the flight. Draw from far to
 * near, with opaque depth testing. Its metre coordinates stay in the Stage.
 * Missing the optional atlas? SkyPassage can continue with its existing banks.
 */
internal class MistBanks private constructor(parent:Entity,atlas:TextureResource,resources:FlightResources) {
    companion object {
        fun load(parent:Entity,resources:FlightResources):MistBanks? {
            val atlas=try {
                TextureResource.load("air/mist.png",LoadType.FROM_ASSETS,TextureCreateOption().apply {
                    colorSpace=TextureColorSpace.RAW
                })
            } catch(_:ResourceLoadingException) { return null }
            return MistBanks(parent,resources.own(atlas) { it.close() },resources)
        }
    }

    private val frame=MistFrame()
    private val material=resources.own(UnlitMaterial.create(BlendingMode.TRANSPARENT)) { it.close() }.apply {
        setBaseColorTexture(atlas)
        setDepthWrite(false)
        setDepthTest(true)
        setCullingMode(MaterialCullingMode.NONE)
    }
    private val resource:MeshResource
    private val upload=MeshUpload("CloudBanks")
    private val writer=RawMeshBufferWriter(::write)
    private val root:Entity

    init {
        // DynamicSurface has only position + colour. Interleave the atlas UV
        // in this one batch, retaining the same contiguous buffer upload.
        val indices=frame.indices()
        val desc=RawMeshDescriptorBuilder().use {
            it.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=24))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,
                    isNormalized=true,recordByteOffset=12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,
                    recordByteOffset=16))
                .vertexCount(frame.data.size/6).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(Vector3.ZERO,Vector3(240f)))
                .addSubMesh(0,indices.size,0,"CloudBanks").build()
        }
        resource=desc.use { spec ->
            RawMesh.create(spec).use { raw ->
                check(raw.populateVertexBuffer(0,::write))
                check(raw.populateIndicesBuffer { dst -> dst.asShortBuffer().put(indices); true })
                resources.own(MeshResource.createWithRawMesh(raw,"CloudBanks")) { it.close() }
            }
        }
        root=parent.node("CloudBanks")
        root.enabled=false
        root.components.set(ModelComponent(resource,material))
        root.components.set(DynamicShadowComponent(false,false))
        // Vertices are 4–126 m away but the dynamic mesh origin sits at
        // the flight frame. Sort the mist behind both AttachmentPanels.
        root.components.set(SortAsUIElementComponent(-8f))
    }

    private fun write(dst:ByteBuffer):Boolean {
        if(dst.capacity()<frame.data.size*4)return false
        dst.asIntBuffer().put(frame.data)
        return true
    }

    /** True suppresses the old large billboards, also during a close-up. */
    fun update(g:Game,horizon:Int,lightFrame:Quat,bolt:Float,fires:HullFires):Boolean {
        val use=!g.menu && horizon in 1..8
        val active=use && !g.showReport
        if(!active) {
            root.show(false)
            return use
        }
        val sun=lightFrame.rotateVector(zAxis)
        val inv=1f/max(.35f,-sun.z)
        val visible=frame.draw(g,horizon,sun.x*inv,sun.y*inv,bolt,fires,pack=upload.ready)
        root.show(visible)
        if(visible && !upload.submit(resource,writer)) {
            root.show(false)
            return false
        }
        return true
    }

}

/** Fixed topology. Every patch is a gently curved strip, with a transparent
 * gutter to stop the atlas border from appearing at oblique angles. */
internal class MistFrame {
    private companion object {
        const val COLS=11
        const val ROWS=5
        const val PATCH=COLS*ROWS
        const val SHAFTS=6
        const val BANKS=14
        const val SPRAY=5
        const val SMOKE=12*2 // one fed column and one separating puff per breach
    }
    val data=IntArray((BANKS+SHAFTS+SMOKE+SPRAY)*PATCH*6)
    private var next=0
    private var aimX=0f
    private var aimY=0f
    private var gain=1f

    fun indices():ShortArray {
        val patch=DynamicSurface.grid(COLS,ROWS)
        return ShortArray((SHAFTS+BANKS+SMOKE+SPRAY)*patch.size){ i ->
            (i/patch.size*PATCH+patch[i%patch.size]).toShort()
        }
    }

    private fun vertex(x:Float,y:Float,depth:Float,r:Float,g:Float,b:Float,
                       alpha:Float,tile:Int,u:Float,v:Float,retain:Float=0f) {
        val dx=x/depth-aimX
        val dy=y/depth-aimY
        val clear=smoothStep(.0049f,.049f,dx*dx+dy*dy)
        data[next++]=x.toRawBits()
        data[next++]=y.toRawBits()
        data[next++]=(-depth).toRawBits()
        val floor=if(tile>=4).19f else retain
        val focus=floor+(1f-floor)*clear
        data[next++]=DynamicSurface.rgba(r,g,b,alpha*gain*focus)
        data[next++]=((tile+.016f+.968f*u)*.125f).toRawBits()
        data[next++]=(.011f+.978f*v).toRawBits()
    }

    /** A ship trails smoke with the local stern, even when it turns.
     *  A rolling curl changes its silhouette. Hot gas stays at the wound
     *  while the blacker ash travels up and aft, away from adjacent guns.
     *  A second layer separates, rotates and rises through the plume. Both
     *  sample the self-shadowed density bakes from combustion.py. */
    private fun exhaust(fires:HullFires,bolt:Float,patches:Int) {
        next=(SHAFTS+BANKS)*PATCH*6
        val end=next+patches*PATCH*6
        for(i in 0 until fires.count) {
            val f=fires.breaches[i]
            if(f.opacity<.019f || f.power<.012f || f.z> -4f)continue
            val base=next
            val b=f.basis
            val t=f.age
            val phase=f.phase
            val swell=.85f+.16f*cos(phase)+.14f*sin(t*2.6f+phase)
            val rise=smoothStep(.0f,1.61f,t)
            val r=f.radius*(if(f.boiler)1.21f else 1f)
            val size=(.26f+.74f*rise)*r
            val roll=.5f+.5f*sin(phase*1.37f)
            val drift=(b.wx*3.69f-1.29f)*swell
            val speed=2.02f+.51f*cos(phase*1.94f)
            val outward=sign(f.u)*r
            val opacity=1.31f*sqrt(f.power)*smoothStep(.06f,.67f,t)*(.83f+.16f*roll)
            for(k in 0 until COLS) {
                val q=k.toFloat()/(COLS-1)
                val v=q*q
                val gust=sin(phase+q*8.16f-speed*t)
                val steam=.43f*gust+.21f*cos(phase*2.1f+q*17f-3.6f*t)
                val lift=size*(q*(5.42f+2.21f*roll)+steam*q-.39f)
                val spread=(.71f+q*(1.5f+1.22f*roll))*(1.03f+.22f*steam)
                val x=f.x+b.nx*outward*.44f+size*(drift*v+steam*q-.28f*q)
                val y=f.y+b.ny*outward*.44f+lift
                val z=f.z+b.nz*outward*.44f+size*(b.wz*2.1f*v+.42f+.15f*steam)
                val fire=f.power*smoothStep(.61f,.108f,q)
                val rim=(.18f+.369f*bolt)*q
                val a=opacity*(.96f+.08f*gust)*smoothStep(1f,.59f,q)
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val cross=u*2f-1
                    val dx=spread*size*cross
                    val lip=rim*(.25f+.75f*abs(cross))
                    val depth=max(3f,-z+size*(.24f*cross*cross-.12f))
                    val py=y+size*(.39f*cross*gust-.11f*cross)
                    next=base+(j*COLS+k)*6
                    val heat=fire*(.79f-.24f*cross*gust+.12f*gust)
                    vertex(x+dx,py,depth,.027f+lip+1.18f*heat,.036f+lip*1.1f+.268f*heat,
                        .05f+lip*1.27f+.038f*heat,a,4+i%3,if(i%2==0)u else 1-u,q)
                }
            }
            val p=(t*(.51f+.13f*roll)+i*.313f)%1f
            val cloud=opacity*.782f*smoothStep(0f,.25f,p)*smoothStep(1f,.62f,p)
            val arc=phase+.64f*p
            val ca=cos(arc)
            val sa=sin(arc)
            val width=size*(.834f+1.64f*p)
            val x=f.x+size*(drift*p*p+.45f*sa-.2f)
            val y=f.y+size*(.62f+p*(4.52f+1.27f*roll))
            val z=f.z+size*(1.13f+b.wz*p*p*2.1f)
            val heat=smoothStep(.72f,.05f,p)*f.power
            for(j in 0 until ROWS)for(k in 0 until COLS) {
                val u=j.toFloat()/(ROWS-1)
                val v=k.toFloat()/(COLS-1)
                val a=u*2f-1f
                val b2=v*2f-1f
                val horiz=width*(a*ca-b2*sa)
                val up=width*(a*sa+b2*ca)
                val scatter=(.051f+.127f*bolt)*(.92f+up/width*.54f)
                vertex(x+horiz,y+up,max(3f,-z+.23f*width*(a*a+b2*b2)),
                    scatter+.76f*heat,scatter*1.09f+.134f*heat,scatter*1.26f,cloud,7,u,v)
            }
            if(next>=end)break
        }
        if(next<end)data.fill(0,next,end)
    }

    private val crater=HullFires.Basis()

    /** Reuse the convoy's translucent patches in the volcanic passage. The
     * chimney is fixed to the displaced vent in terrain_lava.py. The lee-side
     * steam layer is advected by the wind and gradually rips off the shelf. */
    private fun caldera(g:Game) {
        val t=g.time
        val surge=window(t,1549.7f,1550.9f,1551.4f,1556f)+
            window(t,1610.71f,1611.42f,1612.4f,1616.6f)+
            window(t,1724.7f,1725.48f,1726.32f,1730.57f)
        next=(SHAFTS+BANKS)*PATCH*6
        val end=next+SMOKE*PATCH*6
        // Far banks first. Twelve shelves plus four distant skerries with
        // a second layer each occupy at most twenty of the twenty-four slots.
        for(layer in 0..1)for(o in g.objects) {
            if(o.kind!=GameKind.CINDER || o.z> -6f || o.size<1.25f)continue
            val far=o.slot>=16
            if(far!=(layer==0))continue
            val r=.5f*o.size
            val depth=-o.z
            if(abs(o.x)-1.38f*r>1.53f*depth)continue
            val alpha=smoothStep(1.3f,8f,r)*smoothStep(7f,23f,depth)
            if(alpha<.01f)continue
            val phase=2.4f*o.slot
            val pulse=.51f+.34f*sin(.69f*t+phase)+.15f*cos(1.33f*t+phase)
            val pressure=(if(far).49f else .21f)+.36f*surge+.049f*pulse
            val wind=.41f+.125f*cos(t*.53f+phase)
            crater.set(o)
            val cx=o.x+r*(-.196f*crater.nx+.47f*crater.ux+.129f*crater.wx)
            val cy=o.y+r*(-.196f*crater.ny+.47f*crater.uy+.129f*crater.wy)
            val cz=o.z+r*(-.196f*crater.nz+.47f*crater.uz+.129f*crater.wz)
            val base=next
            val high=r*((if(far)1.16f else .98f)+.36f*pulse+.53f*surge)
            for(k in 0 until COLS) {
                val q=k.toFloat()/(COLS-1)
                val curl=.084f*sin(phase+q*10.3f-2.06f*t)+.042f*sin(phase+q*21f-4.2f*t)
                val x=cx+r*(q*curl-wind*q*q)
                val y=cy+high*(q-.074f)
                val z=cz+r*(.136f+.077f*q-.23f*q*q)
                val radius=r*(.104f+.331f*q+curl*q+.041f*surge)
                val ember=smoothStep(.48f,.04f,q)*(.292f+.142f*pulse+.36f*surge)
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val w=u*2f-1f
                    val blue=.067f+.054f*q+.086f*(1f-u)*q
                    val a=alpha*pressure*(.94f+.07f*w)*smoothStep(1f,.72f,q)
                    next=base+(j*COLS+k)*6
                    vertex(x+w*radius,y+r*w*curl,max(3.3f,-z+radius*.43f*w*w),
                        blue+.92f*ember,.88f*blue+.211f*ember,1.16f*blue+.036f*ember,
                        a,4+o.slot%3,u,q)
                }
            }
            if(far) {
                val py=o.y-.19f*r+.263f*r*sin(.42f*t+phase)
                val px=o.x+.33f*r*cos(.22f*t+phase)
                val pz=depth-1.08f*r
                val bank=next
                for(k in 0 until COLS) {
                    val v=k.toFloat()/(COLS-1)
                    val lane=v*2f-1
                    val wave=sin(lane*5.1f+.56f*t+phase)*.144f
                    val x=px+1.74f*r*lane
                    val depth=pz+r*.28f*lane*lane
                    for(j in 0 until ROWS) {
                        val u=j.toFloat()/(ROWS-1)
                        next=bank+(j*COLS+k)*6
                        vertex(x,py+(.76f*(1-2*u)+wave)*r,depth,
                            .186f+.063f*u,.143f-.025f*u,.166f-.074f*u,.52f*alpha,1,u,v)
                    }
                }
            }
        }
        if(next<end)data.fill(0,next,end)
    }

    /** Bow waves of cloud peeled off the rising head. The crest throws
     * sheets out on ballistic arcs; the bottom lags behind and breaks up.
     * Eight patches are reserved only in the short collision window. */
    private fun breach(t:Float,bolt:Float) {
        next=(SHAFTS+BANKS+SMOKE-8)*PATCH*6
        for(i in 0 until 8) {
            val s=if(i%2==0)-1f else 1f
            val wave=i/2
            val dt=t-488.36f-wave*.476f-.074f*(i%2)
            val focus=window(dt,-.26f,.19f,.68f,2.46f)
            if(focus<.002f) {
                data.fill(0,next,next+PATCH*6)
                next+=PATCH*6
                continue
            }
            val base=next
            val front=23.3f-wave*1.76f
            val seed=2.139f*i
            val p=dt.coerceAtLeast(0f)
            val speed=10.7f+2.24f*cos(seed)
            val x0=3.91f+2.35f*wave
            val y0=-10f+4.27f*wave
            for(k in 0 until COLS) {
                val q=k.toFloat()/(COLS-1)
                val drift=p*(.56f+.44f*q)+q*.32f
                val curl=sin(8.83f*q-dt*4.91f+seed)
                val x=s*(x0+drift*(5.66f+.74f*wave)+q*(5f+curl))
                val y=y0+drift*(speed+2.76f*q)-5.17f*drift*drift+q*(5.94f+curl)
                val z=front-2.52f*drift+q*.95f
                val width=2.96f+q*(3.4f+.86f*curl)+p*1.17f
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val w=2*u-1f
                    val light=.39f+.29f*q+.17f*(1f-u)+.24f*bolt
                    next=base+(j*COLS+k)*6
                    vertex(x+s*width*w,y-width*w*.486f,max(4.21f,z+width*w*w*.29f),
                        light*.59f,light*.886f,light,.71f*focus,4+i%3,u,q)
                }
            }
        }
    }

    private val brow=HullFires.Basis()

    /** The paired dark slits in leviathan.py are roughly 22 m apart.
     * Water carried by the first impulse rises fast, the following vapour
     * expands and hangs in the slipstream. Each side has its own release
     * and velocity. Reuse the inactive aft smoke patches for both jets. */
    private fun exhale(w:GameObject,age:Float,sky:Int,sx:Float,bolt:Float) {
        val b=brow
        b.set(w)
        val r=w.size*.5f
        val first=(SHAFTS+BANKS+SMOKE-12)*PATCH*6
        for(i in 0 until 12) {
            val slot=first+i*PATCH*6
            val side=if(i<6)1f else -1f
            val layer=i%6
            val elapsed=age-.255f*layer-(if(side<0f)KunSpray.STAGGER else 0f)
            val pressure=window(elapsed,-.01f,.23f,1.02f,3.41f)
            if(pressure<.004f)continue
            val id=i*2.39996f
            val ventU=side*(KunSpray.LATERAL+.005f*sin(id))
            val ventV=KunSpray.HEIGHT
            val ventW=KunSpray.LONGITUDINAL+.014f*cos(id)
            val x=w.x+r*(b.nx*ventU+b.ux*ventV+b.wx*ventW)
            val y=w.y+r*(b.ny*ventU+b.uy*ventV+b.wy*ventW)
            val z=w.z+r*(b.nz*ventU+b.uz*ventV+b.wz*ventW)
            if(z> -18f || abs(x)> -z*1.26f+84f || abs(y)> -z*1.41f+65f)continue
            val speed=49.7f+6.88f*cos(id)-layer*2.8f
            val light=smoothStep(.86f,.02f,abs(x/-z-sx))
            val warm=sky==3
            val tint=if(warm)1.07f+.37f*light else .64f+bolt*.38f+.27f*light
            for(k in 0 until COLS) {
                val v=k.toFloat()/(COLS-1)
                val p=max(.001f,elapsed-(1f-v)*.64f)
                val travel=1f-exp(-.973f*p)
                val curl=sin(id+v*6.8f-2.92f*p)
                val up=speed*travel+4.8f*v+2.1f*travel*curl
                val aft=3.1f*travel+p*(3.7f+2.3f*p)+.87f*v
                val spread=side*(9.2f*travel+2.8f*curl*travel)
                val wind=.39f*curl+1.57f*p*sin(id+.27f*p)
                val cx=x+b.nx*spread+b.ux*up+b.wx*aft+wind
                val cy=y+b.ny*spread+(.26f+.74f*b.uy)*up+b.wy*aft
                val cz=z+b.nz*spread+b.uz*up+b.wz*aft
                val width=2.37f+travel*(7.4f+4.99f*v+curl*1.61f)+2.25f*p
                val opacity=pressure*(.77f-.173f*p)*(.90f+.10f*curl)
                val key=tint*(.67f+.33f*v)
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val a=2*u-1f
                    next=slot+(j*COLS+k)*6
                    vertex(cx+a*width,cy+v*travel*width*.71f-a*width*(.12f*p+.06f),
                        max(5f,-cz+.24f*width*a*a),
                        key*(if(warm)1f else .68f),key*.91f,key*(if(warm).85f else 1f),
                        opacity,if(layer%2==0)1 else 2,u,v,.68f)
                }
            }
        }
    }

    fun draw(g:Game,sky:Int,sx:Float,sy:Float,bolt:Float,fires:HullFires,pack:Boolean=true):Boolean {
        val t=g.time
        val fleet=t<25f
        val bridge=if(fleet)window(t,14f,15.1f,22.9f,24f)
            else smoothStep(35f,43f,t)*smoothStep(997f,992f,t)
        val reportFade=if(t<780f)smoothStep(770f,765f,t) else smoothStep(780f,782f,t)
        val ocean=sky==5
        val frost=sky==4
        val fire=sky==6
        val eclipse=sky==7
        val night=sky==8
        val eye=g.eyePass.coerceIn(0f,1f)
        val visibility=if(sky>=4) smoothStep(997f,1001f,t) else bridge*reportFade
        gain=visibility*(1-.81f*eye)
        if(gain<.004f)return false
        if(!pack)return true // Preserve fallback and retry cadence only while visible.
        aimX=g.aimX*Game.SLOPE_X
        aimY=g.aimY*Game.SLOPE_Y
        next=0
        val rain=sky==2
        val pink=sky==3
        // The convergence follows the baked sun. No camera-space overlay.
        for(i in 0 until SHAFTS) {
            val a=(when { ocean->.09f;rain->.58f;eclipse->.802f;pink->-.08f;else->-.49f })+
                (i-2.5f)*.229f+.049f*sin(.131f*t+2.42f*i)
            val dx=sin(a)
            val dy=-cos(a)
            val reach=(if(ocean)1.76f else .67f)+.24f*cos(i*4.3f)
            val broad=.064f+.071f*(1f+cos(i*2.83f))
            val energy=(.78f+.18f*cos(.47f*t+i*4.12f))*
                when { ocean->.082f;rain->.105f+.044f*bolt;frost->.047f;night->.038f
                    fleet->.042f;fire->.085f;eclipse->.049f;else->.097f }
            val r=when { ocean->.089f;rain||night||eclipse->.32f;frost->.44f;else->1f }
            val green=when { ocean->.60f;rain||night->.53f;eclipse->.67f;frost->.84f;fire||fleet->.36f;else->.754f }
            val b=when { ocean||frost||night||eclipse->1f;rain->.78f;fire->.087f;fleet->.28f;else->.441f }
            for(j in 0 until ROWS)for(k in 0 until COLS) {
                val u=j.toFloat()/(ROWS-1)
                val v=k.toFloat()/(COLS-1)
                val d=126f-17f*v-.82f*i
                val length=(if(eclipse).121f else .043f)+reach*v
                val cross=(2*u-1)*(.008f+broad*v)
                vertex((sx+length*dx+cross*dy)*d,(sy+length*dy-cross*dx)*d,
                    d,r,green,b,energy,3,u,v)
            }
        }

        // Index by travelled distance so pause, restart and checkpoint have
        // identical clouds. On wrap a fully faded bank moves to the back.
        val advance=.34f*g.distance+.62f*t
        val crossing=floor(advance/6f).toInt()
        val offset=advance-6f*crossing
        for(n in 0 until BANKS) {
            val seed=(crossing-n+256) and 255
            val phase=seed*2.398f
            val side=if(seed%2==0)1f else -1f
            val d=102f-offset-n*6f
            val low=frost || night || seed%3==0
            val p=t*.22f+phase
            val x=if(low)side*(.247f*d+4.13f) else side*((.364f+.096f*cos(.826f*phase))*d+9.4f)
            val y=if(low)(-.293f+.098f*cos(phase))*d-5.8f else (.291f*sin(phase*1.44f)-.049f)*d
            val cx=x+1.3f*cos(p)+g.curveOffset(d)
            val cy=when {
                frost->-4.86f-.12f*d+.31f*sin(p)
                ocean->y-2.2f+.74f*sin(.35f*p)
                else->y+.76f*sin(.69f*p)+g.dive*1.62f
            }
            val halfW=(.183f*d+6.1f)*(.97f+.16f*sin(phase))
            val halfH=halfW*when { frost->.135f;ocean->.33f;low->.40f;else->.49f+.12f*cos(phase) }
            val tile=if(low)2 else (seed/3) and 1
            val cover=smoothStep(102f,87f,d)*smoothStep(18f,32f,d)
            val opacity=cover*when {
                frost->.231f;ocean->.172f;night->.157f;eclipse->.257f;fire->.285f;fleet->.185f
                rain->.442f;low->.302f;else->.334f
            }
            // Tint by exposure, preserving a colder shadow on the lee side.
            val key=smoothStep(.92f,.13f,abs(cx/d-sx))
            val r=when { frost->.25f;ocean->.021f;night->.041f;eclipse->.094f+.164f*key;fire->.248f+.083f*key
                rain->.093f+.051f*bolt;fleet->.51f;pink->.93f;else->.56f+.41f*key}
            val green=when { frost->.48f;ocean->.176f;night->.075f;eclipse->.144f+.172f*key;fire->.077f+.073f*key
                rain->.175f+.073f*bolt;fleet->.157f;pink->.531f;else->.746f+.071f*key}
            val b=when { frost->.64f;ocean->.238f;night->.183f;eclipse->.294f+.175f*key;fire->.041f+.042f*key
                rain->.267f+.127f*bolt;fleet->.223f;pink->.522f;else->.958f-.275f*key}
            for(k in 0 until COLS) {
                val v=k.toFloat()/(COLS-1)
                val lane=2*v-1
                val crest=sin(p+4.14f*lane)*.102f+.061f*cos(1.6f*p-7.24f*lane)
                val curl=.084f*sin(phase+lane*2.57f+.25f*t)
                val strength=opacity*(.91f+.09f*cos(p+lane*4.2f))
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val across=1-2*u
                    val vx=cx+halfW*(lane+across*curl)
                    val vy=cy+halfH*(across+crest+lane*(if(frost).049f else .19f)*side)
                    val depth=d+halfH*(.42f*lane*side+.27f*across*across-.21f)
                    // Same row-major grid as the shafts, computed by column
                    // to share the deformation terms among all five rows.
                    next=((SHAFTS+n)*PATCH+j*COLS+k)*6
                    vertex(vx,vy,depth,r,green,b,strength,tile,u,if(side>0)v else 1-v)
                }
            }
        }
        val sprayWave=t in 488.06f..492.38f
        if(fire)caldera(g) else {
            exhaust(fires,bolt,if(sprayWave)SMOKE-8 else SMOKE)
            if(sprayWave)breach(t,bolt)
            else if(fires.count<=6) {
                val age=GameKun.breath(t)
                if(age>=0f)for(o in g.objects) {
                    if(o.kind==GameKind.WHALE && o.slot==0 && o.age>=0f) {
                        exhale(o,age,sky,sx,bolt)
                        break
                    }
                }
            }
        }
        // Thin, wind-sheared layers at different depths. They pass in
        // front of the lower lid, beyond the rider and outside the reticle.
        // Keep the same index buffer when dry by collapsing unused geometry.
        val spray=rain || eye>.0001f || ocean || frost
        val start=(SHAFTS+BANKS+SMOKE)*PATCH*6
        if(!spray) {
            data.fill(0,start)
            return true
        }
        gain=visibility
        for(i in 0 until SPRAY) {
            val side=if(i%2==0)1f else -1f
            val phase=t*(if(rain).68f else .31f)+4.56f*i
            val d=when {
                eye>.0f -> (13f-1.81f*i)*(1-eye)+(8.38f-.76f*i)*eye
                frost -> 29f-3.83f*i
                ocean -> 45f-6.73f*i
                else -> 13f-1.81f*i
            }
            val cx=.49f*side+.24f*sin(phase)
            val cy=if(frost)-.074f-4.95f/d else when(i) {
                1,2 -> .329f+.09f*cos(phase)
                else -> -.342f+.079f*cos(phase)
            }
            val slant=if(frost).018f else if(ocean).107f else -.165f+.053f*sin(phase)
            val height=if(frost).052f else if(ocean).25f else .153f+.032f*cos(phase*.86f)
            val opacity=when {frost->.131f;ocean->.092f;rain->.165f+eye*.136f+.061f*bolt;else->eye*.133f}
            val r=when {frost->.36f;ocean->.023f;rain->.159f+.104f*bolt;else->.93f}
            val green=when {frost->.548f;ocean->.166f;rain->.276f+.133f*bolt;else->.64f}
            val b=when {frost->.69f;ocean->.24f;rain->.364f+.193f*bolt;else->.46f}
            // Evaluate the same ripple once per column, keeping row-major indices.
            val base=start+i*PATCH*6
            for(k in 0 until COLS) {
                val v=k.toFloat()/(COLS-1)
                val lane=v*2f-1f
                val wobble=.137f*sin(lane*4.1f+phase)+.078f*cos(phase*.72f-7f*lane)
                val z=d*(1+.058f*lane*lane)
                for(j in 0 until ROWS) {
                    val u=j.toFloat()/(ROWS-1)
                    val across=1-2*u
                    val dx=.79f*lane+.079f*across
                    val dy=height*(across+wobble)
                    next=base+(j*COLS+k)*6
                    vertex((cx+dx)*z,(cy+dy+slant*dx)*z,z,r,green,b,opacity,(i+1)%3,u,if(side>0)v else 1-v)
                }
            }
        }
        return true
    }
}
