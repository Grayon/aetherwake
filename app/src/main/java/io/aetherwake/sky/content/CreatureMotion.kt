package io.aetherwake.sky.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.BlendShapeControllerComponent
import com.pico.spatial.core.ecs.SkeletonPoseComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.GameKun
import kotlin.math.*

/**
 * Each span station in skin.py has a pivot in bind space. Integrating adjacent
 * rotated bone segments preserves limb length, while the second row of joints
 * lets pressure move the trailing edge independently of the leading edge.
 */
internal class CreatureRig(mesh:Entity, label:String) {
    private val skeleton=SkeletonPoseComponent()
    private val pose:JointPoseCache<Transform>
    val needsPose get() = !pose.valid
    private val frame:FlightPose
    private var warned=false
    private var morph:BlendShapeControllerComponent?=null
    private var lastWeight=-1f
    private var lastHand=-1f
    private var hasOffer=false

    init {
        val target=checkNotNull(mesh.findSkinnedMeshEntity().firstOrNull()) { "Missing skin: $label" }
        target.components.set(skeleton)
        if(label=="whale" || label=="dragon" || label.startsWith("wing_")) {
            val channel=BlendShapeControllerComponent()
            target.components.set(channel)
            val dim=channel.getBlendShapeWeights().size
            Log.i("Aetherwake","$label morph channels=$dim")
            if(dim>0) morph=channel
            hasOffer=label=="dragon"&&dim>1
        }
        val bind=skeleton.getJointTransforms()
        val names=skeleton.getJointNames()
        val count=when {
            label.startsWith("wing") -> 29
            label=="dragon" -> RiderMotion.JOINTS
            label=="jelly" -> 14
            label=="ray" -> 23
            label=="drone" -> 15
            label=="terns" -> TernFlight.JOINTS
            else -> 24
        }
        Log.d("Aetherwake","Rig $label joints=${bind.size} first=${names.take(3)}")
        val indices=rigIndices(label,names.toList(),bind.size,count)
        pose=JointPoseCache(bind,indices)
        frame=FlightPose(Array(count){i->bind[indices[i]].position.let {Joint(it.x,it.y,it.z)}})
    }

    val fingerTip get()=frame.joints[14].let { Vector3(it.x,it.y,it.z) }
    val scarfKnot get()=frame.joints[27].let { Vector3(it.x,it.y,it.z) }

    fun resetPose() = pose.reset()

    private fun send() {
        val accepted=pose.submit(frame.joints,{ j ->
            val scale=if(j.sx==1f&&j.sy==1f&&j.sz==1f) Vector3.ONE else Vector3(j.sx,j.sy,j.sz)
            Transform(Vector3(j.x,j.y,j.z),Quat(j.qx,j.qy,j.qz,j.qw),scale)
        }) { skeleton.setJointTransforms(it) }
        if(!accepted && !warned) {
            warned=true
            Log.e("Aetherwake","Could not update skin")
        }
    }
    private fun deform(weight:Float) {
        if(weight!=lastWeight) {
            morph?.setBlendShapeWeight(0,weight)
            lastWeight=weight
        }
    }
    fun wing(m:FlightMotion,side:Float) {
        deform(m.perch)
        frame.wing(m,side)
        send()
    }
    fun transmission(light:WingIrradiance,side:Float) = light.transmitted(frame,side)
    fun dragon(m:FlightMotion) {
        deform(m.rider.blink)
        val hand=m.rider.openHand
        if(hasOffer&&lastHand!=hand) {
            morph?.setBlendShapeWeight(1,hand)
            lastHand=hand
        }
        frame.dragon(m)
        send()
    }
    fun jelly(t:Float) {frame.jelly(t);send()}
    fun manta(t:Float,bank:Float) {frame.manta(t,bank);send()}
    fun hunter(t:Float,roll:Float) {frame.hunter(t,roll);send()}
    fun terns(passage:TernPassage) {
        TernFlight.pose(frame.joints,passage.time,passage.gust)
        send()
    }
    fun whale(t:Float,bank:Float,storyTime:Float,rest:Float=-1f) {
        if(morph!=null)deform(GameKun.blink(storyTime,rest))
        frame.whale(t,bank)
        send()
    }
}

internal fun rigIndices(label:String,names:List<String>,poses:Int,count:Int)=IntArray(count) { n ->
    val expected="Keel"+n.toString().padStart(2,'0')
    names.indexOfFirst { it.endsWith(expected) }.also {
        check(it in 0 until poses) { "Missing $expected in $label" }
    }
}
