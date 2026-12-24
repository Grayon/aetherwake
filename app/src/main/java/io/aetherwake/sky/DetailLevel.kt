package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.sqrt

/** Apply once in the common flight frame, so both eyes see the same geometry.
 * Only distant silhouettes have a lighter mesh. Keep an overlap in angle and
 * range to avoid swapping each time a formation banks at the cut distance. */
internal object DetailLevel {
    // Short winch cables, the hanging fetter and its snapped remnant are
    // physically different meshes. Never choose them by camera distance.
    fun chain(o:GameObject):String {
        if(o.size<.5f)return "chain_haul"
        val dx=o.x2-o.x; val dy=o.y2-o.y; val dz=o.z2-o.z
        return if(dx*dx+dy*dy+dz*dz<30f*30f)"chain_loose" else "chain"
    }

    // Keep the two attachment points fixed. Cap stretching the wire when
    // the winch pulls in so the holes through its links stay open.
    fun chainSpan(asset:String,size:Float,length:Float):Float=when(asset) {
        "chain"->164f*size
        "chain_loose"->length
        else->(96f*size).coerceIn(.8f*length,1.58f*length)
    }

    fun distant(o:GameObject,wasFar:Boolean):Boolean {
        when(o.kind) {
            JELLY -> return o.slot>=20
            ICE,CINDER,RUIN -> if(o.slot>=16)return true
            ISLAND -> Unit
            SHIP -> if(o.slot<3)return false
            else -> return false
        }
        val distance=sqrt(o.x*o.x+o.y*o.y+o.z*o.z)
        if(o.kind==SHIP)return distance>=70f && o.size<=.22f*distance
        return if(wasFar)distance>=36f && o.size<=.30f*distance
               else distance>=44f && o.size<=.24f*distance
    }
}
