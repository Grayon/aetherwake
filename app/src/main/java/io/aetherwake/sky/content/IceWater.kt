package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameIceSurface.sea
import io.aetherwake.sky.GameIceSurface.slope
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameMagma
import io.aetherwake.sky.GameObject
import io.aetherwake.sky.GamePhase
import java.nio.ByteBuffer
import kotlin.math.*

/** Only the moving contacts. The mirrored mountain range stays in the sky.
 * A single depth-tested draw, sorted behind MistBanks, weapons and panels. */
internal class IceWater private constructor(private val scene:Entity,atlas:TextureResource,resources:FlightResources) {
    companion object {
        fun load(scene:Entity,resources:FlightResources):IceWater? {
            val atlas=try {
                TextureResource.load("air/icewater.png",LoadType.FROM_ASSETS,
                    TextureCreateOption().apply { colorSpace=TextureColorSpace.RAW })
            } catch(_:ResourceLoadingException) { return null }
            return IceWater(scene,resources.own(atlas) { it.close() },resources)
        }
    }

    private val mesh=IceContacts()
    private val material=resources.own(UnlitMaterial.create(BlendingMode.TRANSPARENT)) { it.close() }.apply {
        setBaseColorTexture(atlas)
        setDepthTest(true)
        setDepthWrite(false)
        setCullingMode(MaterialCullingMode.NONE)
    }
    private val upload=MeshUpload("IceWater")
    private val writer=RawMeshBufferWriter(::write)
    private val root=scene.node("IceWater")
    private val resource:MeshResource

    init {
        val indices=mesh.indices()
        val desc=RawMeshDescriptorBuilder().use {
            it.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=24))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,
                    isNormalized=true,recordByteOffset=12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,
                    recordByteOffset=16))
                .vertexCount(mesh.data.size/6).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(Vector3.ZERO,Vector3(330f)))
                .addSubMesh(0,indices.size,0,"IceWater").build()
        }
        resource=desc.use { spec ->
            RawMesh.create(spec).use { raw ->
                check(raw.populateVertexBuffer(0,::write))
                check(raw.populateIndicesBuffer { dst -> dst.asShortBuffer().put(indices); true })
                resources.own(MeshResource.createWithRawMesh(raw,"IceWater")) { it.close() }
            }
        }
        root.enabled=false
        root.components.set(ModelComponent(resource,material))
        root.components.set(DynamicShadowComponent(false,false))
        root.components.set(SortAsUIElementComponent(-9f))
    }

    private fun write(dst:ByteBuffer):Boolean {
        if(dst.capacity()<mesh.data.size*4)return false
        dst.asIntBuffer().put(mesh.data)
        return true
    }

    fun update(g:Game,head:Vector3?=null) {
        if(g.phase!=GamePhase.ICEBOUND && g.phase!=GamePhase.VOLCANIC) {
            root.show(false)
            return
        }
        val eye=if(head!=null && head.x in -256f..256f && head.y in -256f..256f &&
            head.z in -256f..256f)scene.convertPositionFrom(head,null) else null
        root.show(mesh.draw(g,eye?.x?:0f,eye?.y?:0f,eye?.z?:0f,pack=upload.ready) && upload.submit(resource,writer))
    }

}

/** The flight origin is inertial. Use a shallow inclined plane in flight
 * metres to match the perspective of the baked ice channel. Both eyes see
 * the same intersections. No headset transform or screen-space effect. */
internal class IceContacts {
    companion object {
        private const val COLS=15
        private const val ROWS=9
        private const val PATCH=COLS*ROWS
        private const val COUNT=20 // sun, twelve floes, four shelves, two whales and a submerged body
        private val hotRows=floatArrayOf(0f,.139f,.221f,.266f,.316f,.435f,.56f,.734f,1f)
        private val hotDepth=floatArrayOf(-.26f,-.115f,-.037f,0f,.054f,.195f,.405f,.69f,1.31f)

        private val rows=floatArrayOf(0f,.125f,.25f,.32f,.43f,.55f,.69f,.84f,1f)
        private val sinRow=FloatArray(ROWS) { sin(rows[it]*18f) }
        private val cosRow=FloatArray(ROWS) { cos(rows[it]*18f) }
        private val depth=floatArrayOf(-.105f,-.043f,0f,.049f,.215f,.551f,.91f,1.28f,1.735f)
        // Stations from the whale GLB: longitudinal position, underside,
        // back. Avoid spray from fins that only pass above the water.
        private val stations=floatArrayOf(-.91f,-.124f,.032f, -.69f,-.216f,.061f,
            -.42f,-.26f,.09f, -.14f,-.246f,.11f, .12f,-.176f,.116f,
            .39f,-.134f,.013f, .66f,-.072f,.046f, .88f,-.013f,.092f)
    }

    val data=IntArray(COUNT*PATCH*6)
    private val order=arrayOfNulls<GameObject>(COUNT)
    private var next=0
    private var fade=0f
    private var dive=0f
    private var t=0f

    fun indices():ShortArray {
        val patch=DynamicSurface.grid(COLS,ROWS)
        return ShortArray(COUNT*patch.size){ i ->
            (i/patch.size*PATCH+patch[i%patch.size]).toShort()
        }
    }

    fun draw(g:Game,eyeX:Float=0f,eyeY:Float=0f,eyeZ:Float=0f,pack:Boolean=true):Boolean {
        val lava=g.phase==GamePhase.VOLCANIC
        if((g.phase!=GamePhase.ICEBOUND && !lava) || g.showReport)return false
        t=g.time
        dive=g.dive
        fade=if(lava)smoothStep(1549.9f,1551.86f,t)*smoothStep(1768f,1766.2f,t)
            else smoothStep(998.6f,1003.4f,t)*smoothStep(1198.9f,1195.8f,t)
        if(fade<=0f)return false
        if(!pack)return true // Visible. Consume one backoff slot without staging vertices.
        next=0
        sun(lava,eyeX,eyeY,eyeZ)
        var count=0
        for(i in g.objects.indices) {
            val o=g.objects[i]
            if(o.age<0f || o.z>=-6f || o.size<.5f)continue
            if(lava) {
                if(o.kind!=GameKind.CINDER)continue
            } else if(o.kind!=GameKind.ICE && o.kind!=GameKind.WHALE)continue
            if(count==COUNT-2)break
            var k=count++
            while(k>0 && order[k-1]!!.z>o.z) {
                order[k]=order[k-1]
                k--
            }
            order[k]=o
        }
        for(i in 0 until count) {
            val o=order[i]!!
            if(lava)cinder(o) else if(o.kind==GameKind.WHALE)wake(o) else floe(o)
            order[i]=null
        }
        data.fill(0,next)
        return true
    }

    /** Surface specular path in metres. Reflect the directional sky probe in
     * the sloping sea, then scatter the narrow lobe across short wind facets.
     * The eye changes the illumination, never the apparent position of a rock. */
    private fun sun(lava:Boolean,eyeX:Float,eyeY:Float,eyeZ:Float) {
        val yaw=if(lava).071f*sin(.16f*t) else .042f*sin(.091f*t)+.026f*cos(.25f*t)
        val pitch=if(lava).027f*sin(.19f*t)+.096f*dive else .011f*sin(.37f*t)+.12f*dive
        val x0=if(lava)-.571f else -.78f
        val y0=if(lava).286f else .225f
        val forward=cos(pitch)-y0*sin(pitch)
        val inv=1f/(forward*cos(yaw)+x0*sin(yaw))
        val aim=(x0*cos(yaw)-forward*sin(yaw))*inv
        val elevation=(y0*cos(pitch)+sin(pitch))*inv
        val phase=t*1.86f
        for(row in 0 until ROWS) {
            val v=row.toFloat()/(ROWS-1)
            val d=6.44f/(.084f+.916f*v)
            val width=.38f+.39f*v
            val ripple=sin(phase-row*2.71f)
            val base=if(lava)GameMagma.clearance(dive) else 3.28f-.68f*dive
            val m=if(lava)GameMagma.slope(d*aim,d,t,dive) else slope(d*aim,d,dive)
            val h= -base-m*d
            val delta=(eyeY-h)/max(5f,d+eyeZ)-elevation-2f*m
            val sunGain=1f/(1f+19f*delta*delta)
            for(col in 0 until COLS) {
                val q=2f*col/(COLS-1)-1f
                val wind=sin(phase*1.97f+col*3.782f-row*1.29f)
                val flash=cos(phase*2.23f-col*6.98f+row*3.49f)
                val dx=q*width
                val x=(aim+dx)*d
                val across=(x-eyeX)/max(5f,d+eyeZ)-aim+.087f*wind+.048f*ripple
                val lobe=sunGain/(1f+26f*across*across)
                val a=fade*(if(lava).29f else .79f)*(.13f+.87f*lobe)*
                    (.69f+.18f*wind+.13f*flash)
                data[next++]=x.toRawBits()
                data[next++]=(h+.034f*wind).toRawBits()
                data[next++]=(-d).toRawBits()
                data[next++]=if(lava)DynamicSurface.rgba(.96f,.39f,.103f,a)
                    else DynamicSurface.rgba(.79f,.93f,1f,a)
                data[next++]=(.875f+.125f*(v+v*(1f-v)*(.081f*ripple+.023f*wind))).toRawBits()
                data[next++]=(.5f+.5f*q+(1f-q*q)*(.021f*wind+.013f*flash)).toRawBits()
            }
        }
    }

    /** Windward half of a volcanic bank. The first rows lift thermal vapour
     * above the lip. From the contact down, intersect rays from the mirrored
     * cliff with the lake. The opaque centre covers the submerged basalt. */
    private fun cinder(o:GameObject) {
        val r=o.size*.5f
        val d= -o.z
        val range=sqrt(o.x*o.x+d*d)
        val gain=fade*smoothStep(.17f,1.24f,r)*smoothStep(.294f,.468f,d/range)
        if(gain<.002f)return
        val dx=o.x/range
        val dz=d/range
        val level=GameMagma.clearance(dive)
        val m=GameMagma.slope(o.x,d,t,dive)
        val phase=7.21f*o.slot+.79f*t
        val start=next
        for(col in 0 until COLS) {
            val u=col.toFloat()/(COLS-1)
            val q=2f*u-1f
            val a=sin(phase+6.31f*q)
            val b=cos(1.42f*phase-14.9f*q)
            val radius=1.24f*r
            val across=q*radius
            val front=r*(.071f+.778f*sqrt(max(0f,1f-2.05f*q*q))+.022f*a+.019f*b)
            val x=o.x+across*dz-front*dx
            val z=max(6.4f,d-across*dx-front*dz)
            val wave=min(.028f*r,.279f)*(a+.6f*b)
            val strand=.092f+.048f*cos(4.01f*q)+.047f*sin(9.2f*q+o.slot*1.92f)
            val y= -level-m*z+wave-strand*r
            val s=sin(phase*2.09f+q*7.26f)
            val c=cos(phase*2.09f+q*7.26f)
            val side=if(o.slot%2==0)u else 1f-u
            for(row in 0 until ROWS) {
                val v=hotRows[row]
                val swirl=s*cosRow[row]+c*sinRow[row]
                val shift=if(row<3) .054f*(3-row)*a else .042f*v*swirl
                val dip=hotDepth[row]*r*(if(row<3)1f+.24f*swirl else 1f)
                val k=max(6.15f/z,level/(level+max(0f,dip)))
                val amber=.90f+.06f*b+.04f*swirl
                val alpha=if(row==0 || row==ROWS-1 || col==0 || col==COLS-1)0f else gain
                var j=start+(row*COLS+col)*6
                data[j++]=((x+shift*r)*k).toRawBits()
                data[j++]=((y-dip)*k).toRawBits()
                data[j++]=(-z*k).toRawBits()
                data[j++]=DynamicSurface.rgba(amber,amber*.938f,amber*.86f,alpha)
                data[j++]=(.5f+.375f*(v+v*(1f-v)*.024f*swirl)).toRawBits()
                data[j]=(side+u*(1f-u)*(.113f*swirl+.072f*b)).toRawBits()
            }
        }
        next+=PATCH*6
    }

    private fun floe(o:GameObject) {
        val r=o.size*.5f
        val d=-o.z
        val range=sqrt(o.x*o.x+d*d)
        val a=fade*smoothStep(.48f,2.2f,r)*smoothStep(.425f,.608f,d/range)
        if(a<.002f)return
        val direction=atan2(o.x,d)+o.yaw
        val broad=cos(2f*direction)
        // Conservative envelope of the waterline triangles near y=0 in
        // ice and ice_far. Both dimensions rotate with the eroded keel.
        strip(o.x,d,r*(.884f+.059f*broad),r*(.916f-.058f*broad),
            r*(if(o.pitch>2f)1.49f else 1.01f),a,o.slot,false)
    }

    private fun wake(o:GameObject) {
        val k=o.size*.5f
        val sx=sin(o.pitch)
        val cx=cos(o.pitch)
        val sy=sin(o.yaw)
        val cy=cos(o.yaw)
        val cr=cos(o.roll)
        if(o.slot==0)submerged(o,k,sx,cx*sy)
        var total=0f
        var x=0f
        var d=0f
        var energy=0f
        // Weighted centre of the submerged sections of the spine. Smooth
        // entry and exit keep the calf wake continuous at the chapter cut.
        for(i in stations.indices step 3) {
            val z=stations[i]*k
            val px=o.x+z*cx*sy
            val pd=-o.z-z*cx*cy
            if(pd<=5f)continue
            val h=(o.y-z*sx-sea(pd,dive,slope(px,pd,dive)))/k
            val weight=smoothStep(.051f,-.068f,h+stations[i+1]*cr*cx)*
                smoothStep(-.119f,.026f,h+stations[i+2]*cr*cx)
            total+=weight
            energy=max(energy,weight)
            x+=px*weight
            d+=pd*weight
        }
        if(total<.002f)return
        val a=fade*energy
        val adult=o.slot==0
        val width=if(adult).238f+.019f*total else .343f+.01f*total
        val r=k*width
        strip(x/total,d/total,r,r*(if(adult)1f else .73f),
            r*(if(adult)1.1f else .85f),a,o.slot+29,true)
    }

    // The long dive continues after the tail has left the surface. Tint
    // only the submerged volume until it leaves the bottom of the channel.
    private fun submerged(o:GameObject,r:Float,sx:Float,skew:Float) {
        val d=-o.z
        val line=sea(d,dive,slope(o.x,d,dive))
        val sink=(line-o.y)/r
        val gain=fade*smoothStep(-.21f,.39f,sink-.57f*sx)
        if(gain<.002f)return
        val range=r/d
        val center=(o.x-.13f*r*skew)/d
        val span=(.65f+.21f*abs(skew))*range
        val high=min(line/d,(o.y+r*(abs(sx)+.383f))/d)
        val low=max(-1.26f,min(high-.18f,(o.y-r*(abs(sx)+.41f))/d))
        val base=next
        for(col in 0 until COLS) {
            val q=2f*col/(COLS-1)-1f
            val f=sin(2.13f*t+q*13f)
            val u=.50f+q*.333f
            for(row in 0 until ROWS) {
                var j=base+(row*COLS+col)*6
                val v=row.toFloat()/(ROWS-1)
                val y=high+(low-high)*v
                val z=max(7f,d*(.56f-.47f*v))
                val falloff=smoothStep(1f,.43f,abs(q))*
                    smoothStep(0f,.26f,v)*smoothStep(1f,.62f,v)
                val a=.812f*gain*falloff
                data[j++]=((center+span*q)*z).toRawBits()
                data[j++]=(y*z).toRawBits()
                data[j++]=(-z).toRawBits()
                data[j++]=DynamicSurface.rgba(.28f,.39f,.53f,a)
                data[j++]=(.5f*(.329f+.157f*(row%2)+.013f*f)).toRawBits()
                data[j]=u.toRawBits()
            }
        }
        next+=PATCH*6
    }

    /** Each strip starts at the facing arc of the hull. The first three
     * rows lift off the meniscus. The remainder bend towards the camera as
     * a foreshortened reflection. Keep the reflected image well behind the
     * flight controls and never offset it independently in the two eyes. */
    private fun strip(x:Float,d:Float,width:Float,thickness:Float,height:Float,
                      gain:Float,seed:Int,wake:Boolean) {
        val length=sqrt(x*x+d*d)
        val dx=x/length
        val dz=d/length
        val rate=if(wake)1.69f else .94f
        val phase=seed*7.193f+rate*t
        val waterSlope=slope(x,d,dive)
        val extent=max(7.4f,d-thickness*(if(wake).911f else .51f))
        val hRatio=1f/extent
        val base=next
        for(col in 0 until COLS) {
            val u=col.toFloat()/(COLS-1)
            val q=(2f*u-1f)*1.485f
            val arc=sqrt(max(0f,1f-q*q*.84f))
            val wave=sin(phase*1.33f+q*5.42f)
            val chop=cos(phase*2.19f-q*13.8f)
            val front=thickness*(.217f+.844f*arc+.033f*wave+.046f*chop)
            val xx=x+q*width*dz-front*dx
            val dd=max(6.7f,d-q*width*dx-front*dz)
            val h=if(wake)sea(extent,dive,waterSlope)*dd*hRatio else sea(dd,dive,waterSlope)
            val spray=if(wake)1.61f else .94f
            val lift=min(height*.011f,.135f)*(wave+.78f*chop)
            val tint=.76f+.12f*wave+.09f*chop
            val edge=smoothStep(1f,.81f,abs(2*u-1))
            val offset=phase*1.67f+q*7.31f
            val s=sin(offset)
            val c=cos(offset)
            val across=if(seed%2==0)u else 1f-u
            for(row in 0 until ROWS) {
                var j=base+(row*COLS+col)*6
                val v=rows[row]
                val sway=s*cosRow[row]+c*sinRow[row]
                val dip=depth[row]*height*(if(row<2)spray else 1f)
                val scale=max(min(1f,6.1f/dd),1f/(1f+max(0f,dip)/(3.14f+.075f*dd)))
                val side=width*(.027f*wave+.029f*chop+.051f*sway)*v
                val y=(h+lift-dip*dd*hRatio)*scale
                val a=gain*edge*(if(row==0 || row==ROWS-1)0f else if(wake).69f else .957f)
                val shade=if(row<3)tint else .94f+.059f*sway
                val vertical=v+v*(1-v)*(.009f*sway+.011f*wave)
                data[j++]=((xx+side)*scale).toRawBits()
                data[j++]=y.toRawBits()
                data[j++]=(-dd*scale).toRawBits()
                data[j++]=DynamicSurface.rgba(.82f*shade,.91f*shade,shade,a)
                data[j++]=(if(wake).375f+.125f*vertical else .375f*vertical).toRawBits()
                data[j]=(across+u*(1-u)*.084f*sway).toRawBits()
            }
        }
        next+=PATCH*6
    }
}
