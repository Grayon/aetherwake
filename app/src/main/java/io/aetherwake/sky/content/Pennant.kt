package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One opaque two-sided draw. The woven pattern rides on the original cloth
 * mesh, including each loose thread. Only positions and RGB change per pose. */
internal class Pennant private constructor(parent:Entity,private val resources:FlightResources) {
    companion object {
        fun create(parent:Entity)=FlightResources.acquire { Pennant(parent,it) }
    }
    /** Centre of the two eyes, relative to the calibrated, rigid flight origin.
     * Reuse one view across actors. A rotation in place cannot move a glint. */
    class View {
        private val inverse=SilkLighting.Frame()
        private val base=SilkLighting.Ray()
        val eye=SilkLighting.Ray()
        fun center(position:Vector3,flightToWorld:Quat) {
            base.set(position.x,position.y,position.z)
            inverse.orient(flightToWorld.x,flightToWorld.y,flightToWorld.z,flightToWorld.w)
        }
        fun follow(position:Vector3) {
            inverse.local(eye,position.x-base.x,position.y-base.y,position.z-base.z)
        }
    }

    private val cloth=Silk()
    private val stream=SilkFrame()
    private val silk=stream.surface
    private val light=stream.light
    private val knotPosition=VectorState()
    private val frame=SilkLighting.Frame()
    private val deckSun=attitude(-2.78f,-.29f,0f)
    private val fill=attitude(.49f,-.77f,0f).rotateVector(zAxis)
    private val root=parent.node("Silk")
    private val transform=root.pose
    private val atlas=resources.own(TextureResource.load("flight/satin.png",LoadType.FROM_ASSETS,TextureCreateOption().apply {
        colorSpace=TextureColorSpace.RAW
        mipmapMode=TextureMipmapMode.GENERATE_ALL
    })) { it.close() }
    private val material=resources.own(UnlitMaterial.create(BlendingMode.OPAQUE)) { it.close() }.apply {
        setCullingMode(MaterialCullingMode.NONE)
        setBaseColorTexture(atlas)
    }
    private val resource:MeshResource
    private val upload=MeshUpload("Silk")
    private val bytes=ByteArray(SilkSurface.SIZE*24)
    private val words=ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asIntBuffer()
    private val writer=RawMeshBufferWriter(::write)

    init {
        for(i in silk.x.indices) {
            words.put(6*i+4,light.u[i].toRawBits())
            words.put(6*i+5,light.v[i].toRawBits())
        }
        val desc=RawMeshDescriptorBuilder().use {
            it.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=24))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,
                    isNormalized=true,recordByteOffset=12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,
                    recordByteOffset=16))
                .vertexCount(SilkSurface.SIZE).indexCount(silk.indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(Vector3.ZERO,Vector3(.88f)))
                .addSubMesh(0,silk.indices.size,0,"Silk").build()
        }
        resource=desc.use { spec ->
            RawMesh.create(spec).use { raw ->
                check(raw.populateVertexBuffer(0,::write))
                check(raw.populateIndicesBuffer { dst -> dst.asShortBuffer().put(silk.indices); true })
                resources.own(MeshResource.createWithRawMesh(raw,"Silk")) { it.close() }
            }
        }
        root.components.set(ModelComponent(resource,material))
        root.components.set(DynamicShadowComponent(false,false))
    }

    private fun write(dst:ByteBuffer):Boolean {
        if(dst.remaining()<bytes.size)return false
        val start=dst.position()
        dst.put(bytes)
        dst.position(start)
        return true
    }
    fun invalidate() {
        knotPosition.invalidate()
        stream.invalidate()
    }
    fun reset() {
        cloth.release()
        invalidate()
    }

    private fun point(out:SilkLighting.Ray,x:Float,y:Float,z:Float,scale:Float,knot:Vector3) {
        frame.local(out,x/scale,y/scale,z/scale)
        out.x-=knot.x; out.y-=knot.y; out.z-=knot.z
    }

    fun update(dt:Float,m:FlightMotion,knot:Vector3,sky:SkyPassage,storm:Float,eyePass:Float,
               view:View,rotation:Quat,x:Float,y:Float,z:Float,scale:Float) {
        knotPosition.write(knot.x,knot.y,knot.z) { transform.setPosition(knot) }
        cloth.advance(dt,m.bank,m.lean,m.perch,m.dive,m.phase,m.beat)
        frame.orient(rotation.x,rotation.y,rotation.z,rotation.w)
        point(light.eye,view.eye.x-x,view.eye.y-y,view.eye.z-z,scale,knot)
        frame.local(light.sky,fill.x,fill.y,fill.z)
        // The same +Z convention and light orientations as Relighting/MistBanks.
        val q=if(sky.pierVisible)deckSun else sky.lightFrame
        frame.local(light.sun,2f*(q.x*q.z+q.w*q.y),2f*(q.y*q.z-q.w*q.x),1f-2f*(q.x*q.x+q.y*q.y))
        if(sky.pierVisible) {
            val a=sky.nearLamp
            val b=sky.farLamp
            point(light.lamp,a.x-x,a.y-y,a.z-z,scale,knot)
            point(light.rail,b.x-x,b.y-y,b.z-z,scale,knot)
        }
        stream.update(cloth,m.clock,sky.daylight,sky.redLight,sky.greenLight,sky.blueLight,
            storm,eyePass,if(sky.pierVisible)scale else 0f,upload) {
            for(i in silk.x.indices) {
                val j=6*i
                words.put(j,silk.x[i].toRawBits())
                words.put(j+1,silk.y[i].toRawBits())
                words.put(j+2,silk.z[i].toRawBits())
                words.put(j+3,DynamicSurface.rgba(silk.red[i],silk.green[i],silk.blue[i]))
            }
            resource.updateRawMeshVertexBuffer(0,writer)
        }
    }

    fun close() {
        closeAll({ if(root.valid)root.destroy() },resources::close)
    }
}
