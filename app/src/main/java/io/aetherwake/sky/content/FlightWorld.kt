package io.aetherwake.sky.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.*
import io.aetherwake.sky.GameKind.*
import kotlinx.coroutines.CancellationException
import kotlin.math.*

private val modelNames=GameKind.entries.map {
    when(it) {
        BOLT, FIREBALL, BURST, WAKE, BEAM->null // emitted directly by LightField
        else->it.name.lowercase()
    }
}
private val GameObject.hasModel get() = modelNames[kind.ordinal]!=null
private fun GameObject.model(far:Boolean):String = when(kind) {
    DRAGON->"dragon"
    CHAIN->DetailLevel.chain(this)
    DEBRIS->if(slot%3==1)"wreck_rib" else "wreck_plate"
    ISLAND->if(slot%4==1) { if(far)"beacon_far" else "beacon" } else if(far)"island_far" else "island"
    WHALE->if(slot==0) "whale" else "whale_far"
    SHIP->if(far)"dreadnought_far" else "dreadnought"
    CINDER->if(far)"cinder_far" else "cinder"
    JELLY->if(far)"jelly_far" else "jelly"
    RUIN->if(far)"ruin_far" else "ruin"
    ICE->if(far)"ice_far" else "ice"
    else->checkNotNull(modelNames[kind.ordinal])
}

/** Preserve the first wake per wing even if the effect has a delayed start.
 * Only modeled subjects of nonnegative age can retain a pooled actor. */
internal inline fun retainActors(objects:List<GameObject>,wakes:Array<GameObject?>,retain:(Int)->Unit) {
    wakes.fill(null)
    for(i in objects.indices) {
        val o=objects[i]
        if(o.kind==WAKE && o.slot in wakes.indices && wakes[o.slot]==null)wakes[o.slot]=o
        if(o.age>=0f && o.hasModel)retain(o.id)
    }
}

/** The calibration is a reference frame. Movement remains in metres, even on the eye pass. */
internal class FlightWorld private constructor(val stage:Entity,private val debuggable:Boolean) {
    val listener=ListeningPoint()
    val sweep=SweepAim()
    private val forward=Vector3(0f,0f,-1f)
    private val origin=stage.node("FlightOrigin")
    private val scene=origin.node("Flight")
    private val silkView=Pennant.View()
    private val sunlight=Relighting(scene)
    private val air=AerialLight()
    private val irradiance=SkyIrradiance(stage)
    private var heading=Quat(yAxis,0f)
    var recoveryPose=RecoveryPose()
        private set
    private val templates=mutableMapOf<String,Entity>()
    // Procedural meshes, materials and atlases can be created before their
    // enclosing sky or light helper finishes construction. Own each immediately.
    private val scenery=FlightResources()
    private val pools=mutableMapOf<String,MutableList<Actor>>()
    private val active=mutableMapOf<Int,Actor>()
    private val wingWakes=arrayOfNulls<GameObject>(2)
    private val wingOffsets=arrayOf(Vector3(-.058f,-.026f,-.015f),Vector3(.058f,-.026f,-.015f))
    private val targetModes=listOf("mark","focus","lock","ice_lock")
    private val markers=mutableListOf<Entity>()
    private val markerMode=mutableListOf<Int>()
    private val markerPoses=mutableListOf<SightPose>()
    private val reticlePose=SightPose()
    private val titlePosition=Vector3(-1.24f,.171f,-2.37f)
    private val galleryPosition=Vector3(-1.342f,.031f,-2.48f)
    private val pausePosition=Vector3(-.67f,.031f,-2.32f)
    private var menuPosition:Vector3?=null
    private var usedMarkers=0
    private var motion=FlightMotion()
    private lateinit var atmosphere:SkyPassage
    private lateinit var lights:LightField
    private var iceWater:IceWater?=null
    private lateinit var reticle:Entity
    private lateinit var menu:Entity
    private lateinit var hud:Entity
    private lateinit var deck:Entity
    var browsing=false
    private var closed=false
    private var calibrated=false
    private var originHeight=0f
    private var originPos=Vector3(0f,0f,0f)
    private val posture=PostureHeight()
    private val eyeFilter=EyeAimFilter()
    private val rayBuf=FloatArray(2)
    val panelsAttached get() = !closed && ::menu.isInitialized
    private var clock=0f
    var aimX=0f
        private set
    var aimY=0f
        private set
    var eyeActive=false
        private set
    var lookingDown=false
        private set
    val downstroke get() = motion.impulse

    fun preview(position:Vector3,orientation:Quat) {
        // Some runtimes first publish a valid rotation in a temporary
        // floor frame. Follow that origin change, never normal head motion.
        if(!calibrated || abs(stage.convertPositionFrom(position,null).y-originHeight)>.4f)
            follow(position,orientation,true)
    }

    fun follow(
        position:Vector3,
        orientation:Quat,
        recenter:Boolean=false,
        dt:Float=0f,
        inMenu:Boolean=false,
        eyePos:Vector3?=null,
        eyeRot:Quat?=null,
        eyeTimestamp:Long=0L,
        useEye:Boolean=false
    ) {
        val headStage=stage.convertPositionFrom(position,null)
        if(!calibrated||recenter) {
            val gaze=stage.convertRotationFrom(orientation,null).rotateVector(forward)
            val yaw=atan2(-gaze.x,-gaze.z)
            originPos=headStage
            originHeight=headStage.y
            posture.reset(headStage.y)
            eyeFilter.reset()
            heading=Quat(yAxis,yaw)
            recoveryPose=RecoveryPose(originPos+heading.rotateVector(Vector3(0f,0f,-2.32f)),heading)
            origin.pose.setPosition(originPos).setQuaternion(heading)
            silkView.center(position,stage.convertRotationTo(heading,null))
            if(!calibrated)menu.show(true)
            calibrated=true
            if(debuggable)Log.i(TAG,"Flight origin $originPos yaw=$yaw")
        } else {
            val dy=posture.update(dt,headStage.y,inMenu)
            if(dy!=0f) {
                originPos=Vector3(originPos.x,posture.originY,originPos.z)
                originHeight=posture.originY
                recoveryPose=RecoveryPose(originPos+heading.rotateVector(Vector3(0f,0f,-2.32f)),heading)
                origin.pose.setPosition(originPos)
            }
        }
        silkView.follow(position)
        val local=origin.convertRotationFrom(orientation,null)
        val eye=origin.convertPositionFrom(position,null)
        sweep.eye(eye.x,eye.y,eye.z)
        listener.move(eye.x,eye.y,eye.z,local.x,local.y,local.z,local.w)
        val v=local.rotateVector(forward)
        // Separate the controls from the 15-degree aiming envelope using head pitch only,
        // so glancing down at the HUD with eye tracking never opens the pause deck.
        lookingDown=v.y < if(lookingDown)-.275f else -.352f
        val headX:Float
        val headY:Float
        if(projectRayToAim(eye.x,eye.y,eye.z,v.x,v.y,v.z,rayBuf)) {
            headX=rayBuf[0]
            headY=rayBuf[1]
        } else {
            headX=(v.x/max(.2f,-v.z)/Game.SLOPE_X).coerceIn(-1f,1f)
            headY=(v.y/max(.2f,-v.z)/Game.SLOPE_Y).coerceIn(-1f,1f)
        }
        if(useEye) {
            val validEye=eyePos!=null && eyeRot!=null && eyeTimestamp>0L &&
                eyeRot.isFinite() && eyeRot.length()>.9f &&
                eyePos.x.isFinite() && eyePos.y.isFinite() && eyePos.z.isFinite()
            if(validEye) {
                val ePos=origin.convertPositionFrom(eyePos,null)
                val eDir=origin.convertRotationFrom(eyeRot,null).rotateVector(forward)
                val hit=projectRayToAim(ePos.x,ePos.y,ePos.z,eDir.x,eDir.y,eDir.z,rayBuf)
                eyeFilter.update(dt,rayBuf[0],rayBuf[1],hit,eyeTimestamp)
            } else {
                eyeFilter.update(dt,0f,0f,false,0L)
            }
        } else {
            eyeFilter.reset()
        }
        eyeActive=useEye && eyeFilter.active
        if(eyeActive) {
            aimX=eyeFilter.x
            aimY=eyeFilter.y
        } else {
            aimX=headX
            aimY=headY
        }
    }

    fun attachPanels(main:Entity,status:Entity,controls:Entity,dpInMetres:Float) {
        fun place(e:Entity,x:Float,y:Float,z:Float,width:Float,dp:Float) {
            check(origin.addChild(e)) { "Cannot attach flight panel" }
            e.pose.setPosition(Vector3(x,y,z)).setScaleVector(Vector3(width/(dp*dpInMetres)))
        }
        menuPosition=null
        menu=main;hud=status;deck=controls
        menu.enabled=false
        place(main,-1.24f,.171f,-2.37f,1.23f,640f)
        place(status,0f,SweepAim.RISE,-SweepAim.DEPTH,SweepAim.WIDTH,SweepAim.WIDTH_DP.toFloat())
        place(controls,0f,-1.50f,-2.18f,1.64f,900f)
        deck.pose.setQuaternion(Quat(xAxis,-.50f))
        hud.enabled=false
        deck.enabled=false
    }

    private suspend fun load(path:String):Entity {
        val model=Entity.loadSuspend("asset://$path.glb")
        if(closed) {
            withRollback({ if(model.valid)model.destroy() }) { throw CancellationException() }
        }
        return model
    }
    suspend fun prepare() {
        // Reveal the very same 3-D horizon on which the pilot will launch.
        // It stays in place while the heavier meshes and probes are decoded.
        val first=SkyPassage.horizons.first()
        templates[first]=load("air/$first")
        val blueHour=scene.node(first).apply {
            instance(first,this)
            pose.setScaleVector(Vector3(410f)).setQuaternion(attitude(0f,.035f,0f))
        }
        for(name in listOf("dragon","wing_l","wing_r","whale","whale_far","island","drone",
                           "dreadnought","bow","stern","beacon","arch","dreadnought_far","beacon_far","island_far")) templates[name]=load("flight/$name")
        for(name in SkyPassage.horizons.drop(1)) templates[name]=load("air/$name")
        for(name in listOf("sight","chain","chain_haul","chain_loose","core","cover",
                           "anchor","turret","wreck_plate","wreck_rib","missile","wound","mark","lock","focus","ice_lock",
                           "cirrus","squall","terns","jetty","landing","roost","underpier")) templates[name]=load("air/$name")
        for(name in listOf("ice","ruin","jelly","cinder","ray","eclipse","eclipse_wheel",
                           "ice_far","ruin_far","jelly_far","cinder_far"))
            templates[name]=load("abyss/$name")
        irradiance.prepare()
        irradiance.prepareWater()
        if(closed)throw CancellationException()
        sunlight.prepare()
        reticle=instance("sight",scene).also { it.enabled=false }
        atmosphere=SkyPassage(scene,::instance,blueHour,scenery)
        lights=LightField(scene,scenery)
        iceWater=IceWater.load(scene,scenery)
        // Skin enumeration requires an attached, enabled clone. Validate every
        // rig before launch and keep the validated actors for the first spawn.
        for(key in listOf("dragon","whale","whale_far","wound","dreadnought","island","drone",
                          "jelly","jelly_far","ray")) {
            createActor(key,hidden=true)
        }
        preparedStages++
        if(debuggable)Log.i(TAG,"Loaded ${templates.size} models, flight rig, 96 Hz silk and ${SkyPassage.horizons.size} skies")
    }
    private fun instance(key:String,parent:Entity):Entity {
        val e=checkNotNull(templates.getValue(key).clone(Entity.CloneOptions(true,false))) {key}
        return withRollback({ if(e.valid)e.destroy() }) {
            check(parent.addChild(e)) { "Cannot attach $key" }
            sunlight.dress(e,key)
            e
        }
    }

    private fun createActor(key:String,hidden:Boolean=false):Actor = sunlight.binding {
        FlightResources.acquire { rollback ->
            val root=rollback.own(scene.node(key)) { if(it.valid)it.destroy() }
            val actor=Actor(key,root,rollback)
            if(hidden)actor.visible(false)
            pools.getOrPut(key){mutableListOf()}.add(actor)
            actor
        }
    }

    private inner class Actor(val key:String,val root:Entity,rollback:FlightResources) {
        var inUse=false
        var retained=false
        private var shown=true
        private val position=VectorState()
        private val angles=VectorState()
        private val scaling=VectorState()
        private val spin=if(key=="eclipse")VectorState() else null
        private var rotation=Quat(yAxis,0f)
        fun visible(on:Boolean) {
            if(shown==on)return
            root.enabled=on
            shown=on
            invalidatePose()
        }
        val distant=key.endsWith("_far")
        private val transform=root.pose
        private val visual=instance(key,root)
        private val colored=if(key=="dragon")null else Pigment(visual,when(key){
            "whale","wound"->1.204f
            "whale_far"->1.369f
            "island","arch","ruin","beacon","island_far","beacon_far","ruin_far"->1.22f
            "dreadnought","dreadnought_far","bow","stern"->1.46f
            "drone"->1.72f
            "chain","chain_haul","chain_loose"->1.47f
            "missile","turret","core","cover","anchor","wreck_plate","wreck_rib"->1.41f
            "ice","ice_far"->1.39f
            "jelly","jelly_far","ray"->1.77f
            "eclipse","eclipse_wheel"->1.61f
            "cinder","cinder_far"->1.18f
            else->1f
        },key,if(key=="ruin")irradiance.ripples else emptyList())
        private val wheel=if(key=="eclipse")instance("eclipse_wheel",root) else null
        private val rotor=wheel?.let { Pigment(it,1.61f,"eclipse_wheel") }
        private val dragon=key=="dragon"
        private val greatWhale=key=="whale" || key=="wound"
        private val cetacean=greatWhale || key=="whale_far"
        private val rigKey=if(key=="jelly_far")"jelly" else key
        private val rig=if(dragon || cetacean || rigKey=="jelly" || key=="ray" || key=="drone")
            CreatureRig(visual,rigKey) else null
        private val silk=if(dragon)rollback.own(Pennant.create(root),Pennant::close) else null
        private val wings=if(dragon) List(2) { i ->
            val name=if(i==0)"wing_l" else "wing_r"
            val e=instance(name,root)
            e.pose.setPosition(wingOffsets[i])
            CreatureRig(e,name)
        } else emptyList()
        private var rigTime=-1f

        private fun invalidatePose() {
            position.invalidate()
            angles.invalidate()
            scaling.invalidate()
            spin?.invalidate()
            rig?.resetPose()
            for(wing in wings)wing.resetPose()
            silk?.invalidate()
        }

        private fun place(x:Float,y:Float,z:Float) {
            position.write(x,y,z) { transform.setPosition(Vector3(x,y,z)) }
        }

        fun update(o:GameObject,g:Game,dt:Float) {
            val size=o.size
            if(o.kind==CHAIN) {
                val dx=o.x2-o.x; val dy=o.y2-o.y; val dz=o.z2-o.z
                val len=sqrt(dx*dx+dy*dy+dz*dz).coerceAtLeast(.001f)
                val span=DetailLevel.chainSpan(key,size,len)
                place(o.x+dx*.5f,o.y+dy*.5f,o.z+dz*.5f)
                val vertical=abs(dx)+abs(dz)<.00001f
                val angle=acos((dy/len).coerceIn(-1f,1f))
                angles.write(if(vertical)1f else dz,0f,if(vertical)0f else -dx,angle) {
                    transform.setQuaternion(Quat(if(vertical)xAxis else Vector3(dz,0f,-dx),angle))
                }
                scaling.write(span,len,span) { transform.setScaleVector(Vector3(span,len,span)) }
                colored?.shade(.78f+.22f*atmosphere.redLight,.78f+.22f*atmosphere.greenLight,
                    .78f+.22f*atmosphere.blueLight)
                colored?.haze(max(0f,-o.z-.5f*dz),atmosphere,g.time,o.slot)
                return
            }
            val k=when(o.kind) {
                DRAGON,ISLAND,SHIP,BOW,STERN,DRONE,WHALE,ARCH,ICE,RUIN,JELLY,RAY,ECLIPSE,CINDER->.5f*size
                else->size
            }
            if(wheel!=null)spin!!.write(0f,0f,1f,o.trail) { wheel.pose.setQuaternion(Quat(zAxis,o.trail)) }
            val t=g.time
            val modelLight=atmosphere.daylight
            val amber=o.flash
            val light=if(o.kind==TURRET || o.kind==CORE || o.kind==COVER || o.kind==ANCHOR) 1f
                else if(o.kind==SHIP || o.kind==BOW || o.kind==STERN || o.kind==DEBRIS) .78f+.22f*modelLight
                else modelLight
            val y=when {
                dragon -> o.y+motion.heave
                o.kind==ICE && iceWater!=null -> GameIceSurface.height(o,g.dive)
                else -> o.y
            }
            val pitch=if(dragon) o.pitch+motion.nod else o.pitch
            val scale=max(.001f,k)
            place(o.x,y,o.z)
            angles.write(o.yaw,pitch,o.roll) {
                rotation=attitude(o.yaw,pitch,o.roll)
                transform.setQuaternion(rotation)
            }
            scaling.write(scale,scale,scale) { transform.setScaleVector(Vector3(scale)) }
            val tone=if(g.harbourPass && !dragon) .738f else if(cetacean)max(light,.99f) else light
            val marine=if(cetacean && atmosphere.horizon!=8).33f+.67f*g.storm else 0f
            // A close-up sees the cornea dozens of metres ahead of the
            // centre of the skull. Scale the haze to that surface and keep
            // the sky reflection readable when the head spans the horizon.
            val range=when(key) {
                "whale" -> max(0f,-o.z-.112f*o.size)*.43f
                "wound" -> max(0f,-o.z)*.43f
                else -> max(0f,-o.z-o.size*.13f)
            }
            val depth=smoothStep(4f,117f,range)
            val ridge=o.kind==ISLAND || o.kind==ARCH || o.kind==ICE ||
                (o.kind==RUIN && atmosphere.horizon!=5)
            if(ridge) {
                val sun=atmosphere.sunlight
                air.sample(o.x,y,o.z,o.size,sun.x,sun.y,sun.z,t,atmosphere.horizon)
            }
            val attenuation=when(o.kind) {
                RUIN -> if(atmosphere.horizon==5) {
                    // Passing shafts illuminate one face of a tower at a time.
                    val shaft=sin(.86f*t+.089f*o.x+.123f*o.z)
                    (1.237f+.296f*shaft)*(1f-.796f*depth)
                } else air.exposure
                ISLAND,ARCH,ICE -> air.exposure
                CINDER -> 1f-.54f*depth
                SHIP,BOW,STERN -> 1f-.334f*depth
                JELLY,RAY -> 1f-.58f*depth
                else -> 1f
            }
            val reflected=tone*attenuation
            val tintR=reflected*atmosphere.redLight*(1+.024f*marine)+amber*1.14f
            val tintG=reflected*atmosphere.greenLight*(1-.119f*marine)+amber*.25f
            val tintB=reflected*atmosphere.blueLight*(1-.006f*marine)+amber*.076f
            colored?.shade(tintR,tintG,tintB)
            colored?.haze(range,atmosphere,t,o.slot,if(ridge)air else null)
            rotor?.shade(tintR,tintG,tintB)
            if(dragon) {
                rig!!.dragon(motion)
                sunlight.orientWings(rotation,silkView,atmosphere,o.x,y,o.z,scale)
                for((i,wing) in wings.withIndex()) {
                    val side=2f*i-1f
                    wing.wing(motion,side)
                    sunlight.transmit(i,wing,atmosphere,g,motion.perch)
                    val wake=wingWakes[i]
                    if(wake!=null) {
                        val tip=wing.fingerTip+wingOffsets[i]
                        val global=rotation.rotateVector(tip*k)+Vector3(o.x,y,o.z)
                        lights.vapor(global,wake)
                    }
                }
                silk!!.update(dt,motion,rig.scarfKnot,atmosphere,g.storm,g.eyePass,
                    silkView,rotation,o.x,y,o.z,scale)
            } else if(rig!=null) {
                // Stagger independent secondary motions. Nearby wings and the
                // great eye get a new pose on every rendered frame.
                val cadence=when {
                    greatWhale || o.z> -13f -> 0f
                    key=="drone" || o.z> -38f -> .023f
                    else -> .041f
                }
                // A 500 m animal can sweep its flukes through a school of
                // calves. The validated path and the bend must share the
                // story clock, also after jumping from the chapter menu.
                val poseTime=if(!cetacean)clock else if(g.menu)t+g.phaseTime else t
                if(rig.needsPose || poseTime-rigTime>=cadence || rigTime>poseTime) {
                    val local=clock+.761f*o.slot
                    when(rigKey) {
                        "drone" -> rig.hunter(local,o.roll)
                        "ray" -> rig.manta(local,o.roll)
                        "jelly" -> rig.jelly(local)
                        "whale","wound" -> rig.whale(.53f*poseTime,o.roll,t,if(g.menu)g.phaseTime else -1f)
                        else -> rig.whale(poseTime+3.38f*o.slot,o.roll,t)
                    }
                    rigTime=poseTime
                }
            }
        }
        fun release() {
            visible(false)
            rigTime=-1f
            inUse=false
        }
        fun rewind() {
            silk?.reset()
            rigTime=-1f
        }
        fun close() {
            invalidatePose()
            silk?.close()
        }
    }

    // Each slot can switch between four separate marker entities.
    private class SightPose {
        private val position=VectorState()
        private val scaling=VectorState()
        fun invalidate() {
            position.invalidate()
            scaling.invalidate()
        }
        fun place(entity:Entity,x:Float,y:Float,z:Float,scale:Float) {
            position.write(x,y,z) { entity.pose.setPosition(Vector3(x,y,z)) }
            scaling.write(scale,scale,scale) { entity.pose.setScaleVector(Vector3(scale)) }
        }
    }

    private fun target(o:GameObject,n:Int) {
        val modes=targetModes
        val at=n*modes.size
        if(at>=markers.size) {
            val group=FlightResources.acquire { rollback ->
                modes.map { key ->
                    rollback.own(instance(key,scene)) { if(it.valid)it.destroy() }.also { it.enabled=false }
                }
            }
            markers.addAll(group)
            markerMode.add(-1)
            markerPoses.add(SightPose())
        }
        val mode=when {
            o.engaged && atmosphere.horizon==6 -> 3
            o.engaged -> 2
            o.focused -> 1
            else -> 0
        }
        val old=markerMode[n]
        if(old!=mode) {
            markerPoses[n].invalidate()
            if(old>=0)markers[at+old].enabled=false
            markers[at+mode].enabled=true
            markerMode[n]=mode
        }
        // Draw the marker in front of the hardware, exactly on its sightline.
        val f=min(1f,-SweepAim.MARK_DEPTH/o.z)
        val scale=max(.041f*(-o.z),o.size*1.18f).coerceAtMost(-o.z*.141f)
        markerPoses[n].place(markers[at+mode],o.x*f,o.y*f,o.z*f,
            scale*f*(if(o.focused)1.04f+.055f*sin(11*clock) else 1f))
    }

    fun draw(g:Game,dt:Float,paused:Boolean,head:Vector3?=null) {
        clock+=dt
        val open=paused || g.menu
        val t=g.time
        val cinematic=g.cinematic
        menu.show(open)
        if(open) {
            val title=g.phase==GamePhase.TITLE
            // Make room for the volume without moving the flight frame.
            val location=when {
                title -> titlePosition
                paused && browsing -> galleryPosition
                else -> pausePosition
            }
            if(menuPosition!==location) {
                menu.pose.setPosition(location)
                menuPosition=location
            }
        } else menuPosition=null
        val clean=if(debuggable)CaptureFlags.cleanMode else CleanMode.OFF
        hud.show(!open && !clean.hideHud)
        deck.show(!open && !clean.hideHud)
        reticle.show(!open && !cinematic && !clean.hideReticle)
        lights.begin(g,dt)
        atmosphere.update(g,dt,lights,head)
        irradiance.update(atmosphere,heading)
        sunlight.update(g,atmosphere,clock,lights.fires)
        val mount=g.dragon
        val rest=when(g.phase) {
            GamePhase.TITLE->1f
            GamePhase.WON,GamePhase.LOST->0f
            else->smoothStep(25.5f,23.3f,t)
        }
        if(g.phase==GamePhase.WON || g.phase==GamePhase.LOST) {
            // Turn back to the returning pupil without steering at the menu.
            val look=1f-GameKun.blink(t,g.phaseTime)
            motion.rider.watch(Game.DURATION,-.59f-.24f*look,.38f+.22f*look,0f,0f,.36f*look,true)
        } else motion.rider.watch(t,g.aimX,g.aimY,g.charge,g.lastHurt,g.eyePass,g.focused)
        motion.advance(dt,g.speed,g.flap,g.dive,rest,mount.roll,mount.pitch,g.turnIntent)
        retainActors(g.objects,wingWakes) { id -> active[id]?.retained=true }
        val iter=active.iterator()
        while(iter.hasNext()) {
            val actor=iter.next().value
            if(actor.retained)actor.retained=false
            else {actor.release();iter.remove()}
        }
        var marks=0
        val objects=g.objects
        for(i in objects.indices) {
            val o=objects[i]
            if(o.age<0f)continue
            if(o.hasModel) {
                val previous=active[o.id]
                val key=o.model(DetailLevel.distant(o,previous?.distant==true))
                val a=if(previous!=null && previous.key==key)previous else {
                    if(previous!=null) {
                        previous.release()
                        active.remove(o.id)
                    }
                    // Temporarily hidden subjects still own their place in the pool.
                    val actor=pools[key]?.firstOrNull { !it.inUse } ?: createActor(key)
                    actor.inUse=true
                    active[o.id]=actor
                    actor
                }
                val show=!(o.kind==DRAGON && !g.menu && g.showReport)
                a.visible(show)
                if(show)a.update(o,g,dt)
            }
            if((o.targetable || o.engaged) && !open && !cinematic && !clean.hideMarkers && o.z< -1.3f && abs(o.x)<-o.z*1.23f)
                target(o,marks++)
        }
        for(i in marks until usedMarkers) {
            markers[i*targetModes.size+markerMode[i]].enabled=false
            markerMode[i]=-1
        }
        usedMarkers=marks
        if(!open && !cinematic && !clean.hideReticle)reticlePose.place(reticle,
            g.aimX*Game.SLOPE_X*4f,g.aimY*Game.SLOPE_Y*4f,-4f,if(g.focused).083f else .104f)
        else reticlePose.invalidate()
        iceWater?.update(g,head)
        lights.weather(g,dt,atmosphere.bolt)
        lights.flush()
    }

    fun clearActors() {
        motion=FlightMotion()
        clock=0f
        eyeFilter.reset()
        eyeActive=false
        wingWakes.fill(null)
        menuPosition=null
        reticlePose.invalidate()
        markerPoses.forEach { it.invalidate() }
        sunlight.resetPoses()
        pools.values.forEach { it.forEach(Actor::rewind) }
        active.values.forEach(Actor::release)
        active.clear()
        if(::lights.isInitialized)lights.reset()
    }
    fun close() {
        if(closed)return
        closed=true
        try {
            closeAll(
                { pools.values.flatten().releaseAll(Actor::close) },
                { if(stage.valid)stage.destroy() },
                scenery::close,sunlight::close,irradiance::close,
                { templates.values.releaseAll { if(it.valid)it.destroy() } }
            )
        } finally {
            wingWakes.fill(null)
            templates.clear()
            active.clear()
            pools.clear()
        }
    }
    companion object {
        fun create(debuggable:Boolean):FlightWorld {
            val root=Entity()
            return withRollback({ if(root.valid)root.destroy() }) { FlightWorld(root,debuggable) }
        }

        const val TAG="Aetherwake"
        /** Count only stages with their panels, sky, rigs and actor pools ready.
         * The Android launch activity can stay alive after an asset fails. */
        @Volatile var preparedStages=0
            private set
    }
}
