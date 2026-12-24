package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer

/** Fixed topology, CPU-side staging. Only the contiguous copy runs on the SDK schedule thread. */
internal class DynamicSurface(
    resources: FlightResources, parent: Entity, name: String, count: Int, indices: ShortArray,
    radius: Float, blend: BlendingMode=BlendingMode.OPAQUE, sortBias:Float?=null,
    textured:Boolean=false
) {
    val entity=parent.node(name)
    private val stride=if(textured)6 else 4
    private val staging=IntArray(stride*count)
    val material=resources.own(UnlitMaterial.create(blend)) { it.close() }.apply {
        setCullingMode(MaterialCullingMode.NONE)
        if(blend!=BlendingMode.OPAQUE) setDepthWrite(false)
    }
    private val resource:MeshResource
    private val upload=MeshUpload(name)
    private val writer=RawMeshBufferWriter(::write)

    init {
        require(count<=65535 && indices.all { (it.toInt() and 65535)<count })
        val desc=RawMeshDescriptorBuilder().use {
            val layout=it.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=stride*4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,
                    isNormalized=true,recordByteOffset=12))
            if(textured)layout.streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,
                MeshVertexAttributeType.FLOAT2,recordByteOffset=16))
            layout.vertexCount(count).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(Vector3.ZERO,Vector3(radius)))
                .addSubMesh(0,indices.size,0,name).build()
        }
        resource=desc.use { spec ->
            RawMesh.create(spec).use { raw ->
                check(raw.populateVertexBuffer(0,::write))
                check(raw.populateIndicesBuffer { buffer ->
                    buffer.asShortBuffer().put(indices)
                    true
                })
                resources.own(MeshResource.createWithRawMesh(raw,name)) { it.close() }
            }
        }
        entity.components.set(ModelComponent(resource,material))
        entity.components.set(DynamicShadowComponent(false,false))
        // Batch origins lie at the flight frame, even for distant shots.
        // Transparent HUD pixels otherwise occlude beams on some runtimes.
        if(sortBias!=null)entity.components.set(SortAsUIElementComponent(sortBias))
    }

    private fun write(buffer:ByteBuffer):Boolean {
        if(buffer.capacity()<staging.size*4) return false
        buffer.asIntBuffer().put(staging)
        return true
    }

    fun point(i:Int,x:Float,y:Float,z:Float,color:Int) {
        val j=i*stride
        staging[j]=x.toRawBits()
        staging[j+1]=y.toRawBits()
        staging[j+2]=z.toRawBits()
        staging[j+3]=color
    }
    fun texel(i:Int,x:Float,y:Float,z:Float,color:Int,u:Float,v:Float) {
        check(stride==6)
        point(i,x,y,z,color)
        staging[i*stride+4]=u.toRawBits()
        staging[i*stride+5]=v.toRawBits()
    }
    /** Copy only the vertices used this frame into a smaller, topology-identical batch. */
    fun copyPrefix(source:DynamicSurface,vertices:Int) {
        require(stride==source.stride)
        source.staging.copyInto(staging,0,0,vertices*stride)
    }
    fun clearFrom(i:Int) = staging.fill(0,i*stride)
    val ready get()=upload.ready
    inline fun flush(pack:()->Unit={})=upload.submit(resource,writer,pack)
    companion object {
        fun rgba(r:Float,g:Float,b:Float,a:Float=1f):Int {
            fun pack(x:Float)=(x*255f+.5f).toInt().coerceIn(0,255)
            return pack(r) or (pack(g) shl 8) or (pack(b) shl 16) or (pack(a) shl 24)
        }
        fun grid(cols:Int,rows:Int):ShortArray {
            val indices=ShortArray(6*(rows-1)*(cols-1))
            var k=0
            for(y in 1 until rows) for(x in 1 until cols) {
                val i=y*cols+x
                indices[k++]=(i-cols-1).toShort()
                indices[k++]=(i-cols).toShort()
                indices[k++]=i.toShort()
                indices[k++]=i.toShort()
                indices[k++]=(i-1).toShort()
                indices[k++]=(i-cols-1).toShort()
            }
            return indices
        }
    }
}
