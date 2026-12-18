package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.Game
import io.aetherwake.sky.GamePhase
import io.aetherwake.sky.GameFlight
import kotlin.math.*

internal val Entity.pose get() = checkNotNull(components[TransformComponent::class.java])
internal fun Entity.node(name:String):Entity {
    val child=Entity()
    return withRollback({ if(child.valid)child.destroy() }) {
        child.setName(name)
        check(addChild(child)) { "Cannot attach $name" }
        child
    }
}
internal fun Entity.show(on:Boolean) {
    if(selfEnabled!=on) enabled=on
}
internal val xAxis=Vector3(1f,0f,0f)
internal val yAxis=Vector3(0f,1f,0f)
internal val zAxis=Vector3(0f,0f,1f)
internal fun attitude(yaw:Float,pitch:Float,roll:Float)=
    Quat(yAxis,yaw)*Quat(xAxis,pitch)*Quat(zAxis,roll)
internal fun window(t:Float,a:Float,b:Float,c:Float,d:Float)=smoothStep(a,b,t)*smoothStep(d,c,t)

internal class Pigment(entity:Entity,private val scale:Float=1f,label:String="",
                       private val ripples:List<TextureResource> = emptyList()) {
    private var ripple=-1
    private val arsenal=when(label) {
        "core" -> Color4(1.15f,.96f,.71f,1f)
        "wreck_plate","wreck_rib" -> Color4(.82f,.57f,.32f,1f)
        "missile" -> Color4(.50f,.38f,.28f,1f)
        "turret","anchor","cover" -> Color4(.65f,.55f,.42f,1f)
        else -> null
    }
    private val iris=label=="whale"
    private val calf=label=="whale_far"
    private val bell=label=="jelly" || label=="jelly_far"
    private val vent=label=="ray"
    private val lava=label=="cinder" || label=="cinder_far"
    private val glass=label=="bow" || label=="stern" || label=="drone" ||
        label=="dreadnought" || label=="dreadnought_far"
    private val flat=ArrayList<UnlitMaterial>(1)
    private val lit=ArrayList<PhysicallyBasedMaterial>(1)
    private fun collect(e:Entity) {
        e.components[ModelComponent::class.java]?.materials?.forEach {
            when(it) {
                is UnlitMaterial->flat+=it
                is PhysicallyBasedMaterial->lit+=it
            }
        }
        e.getChildren().forEach(::collect)
    }
    init {
        collect(entity)
        if(arsenal!=null)for(m in lit)m.setEmissiveColor(arsenal)
    }
    private var last=-1L
    private var atmosphere=-1L
    fun shade(r:Float,g:Float,b:Float) {
        val key=(r*61f).roundToLong()*65536+(g*61f).roundToLong()*256+(b*61f).roundToLong()
        if(key==last)return
        last=key
        for(m in flat)m.setBaseColor(Color4(r,g,b,1f))
        for(m in lit)m.setBaseColor(Color4(scale*r,scale*g,scale*b,1f))
    }
    // Scatter the sky into distant rough surfaces without colouring the
    // nearby iris. The emissive input here is the additive in-scatter term.
    fun haze(depth:Float,sky:SkyPassage,time:Float,slot:Int,path:AerialLight?=null) {
        if(lit.isEmpty() || arsenal!=null)return
        val haze=path?.mist ?: smoothStep(4f,105f,depth)
        val forward=path?.forward ?: 0f
        val submerged=ripples.isNotEmpty() && sky.horizon==5
        val pulse=when {
            submerged -> .76f+.22f*sin(.91f*time+slot*2.19f)
            bell->.76f+.19f*sin(2.51f*time+2.28f*slot)+.05f*cos(5.7f*time+slot)
            vent->.87f+.12f*cos(6.71f*time)
            lava->.79f+.125f*sin(2.15f*time+.92f*slot)+.069f*sin(4.44f*time+slot)
            else->1f
        }
        val key=((pulse*19f).roundToLong() shl 22)+(haze*65f).roundToLong()+(sky.horizon.toLong() shl 8)+
            ((sky.daylight*13).roundToLong() shl 14)+((forward*haze*34).roundToLong() shl 30)
        // Only nearby stone uses the moving pattern. Stagger the phase so
        // passing towers see different waves and seldom rebind together.
        if(ripples.isNotEmpty()) {
            val dry=ripples.lastIndex
            val frame=if(!submerged) dry else ((13.6f*time+7.384f*slot).toInt()%dry)
            if(ripple!=frame) {
                for(m in lit)m.setEmissiveTexture(ripples[frame])
                ripple=frame
            }
        }
        if(atmosphere==key)return
        // The glass and cornea have dedicated emission masks. Their very
        // dark neutral floor adds a little skylight without washing out
        // grooves near the eye or the relief around the cabin windows.
        val color=when {
            submerged -> {
                val level=pulse*(1f-.737f*haze)
                Color4(.027f*level+.006f*haze,.147f*level+.071f*haze,.171f*level+.112f*haze,1f)
            }
            calf -> sky.aerial(haze*.38f,forward)
            iris -> {
                val energy=.159f+.143f*sky.daylight
                val veil=smoothStep(.46f,1f,haze)
                if(sky.horizon==3) Color4(1.149f*energy+2.92f*veil,1.112f*energy+1.67f*veil,.93f*energy+1.08f*veil,1f)
                else if(sky.horizon==8)Color4(1.28f*energy+.37f*veil,1.35f*energy+.62f*veil,
                    1.39f*energy+.80f*veil,1f)
                else Color4(.90f*energy+.84f*veil,1.16f*energy+1.34f*veil,1.06f*energy+1.76f*veil,1f)
            }
            bell -> {
                val radiance=pulse*(1f-.74f*haze)
                Color4(.108f*radiance,.724f*radiance,.869f*radiance,1f)
            }
            vent -> {
                val jet=pulse*(1f-.59f*haze)
                Color4(1.55f*jet,1.35f*jet,.84f*jet,1f)
            }
            lava -> {
                val heat=pulse*(1f-.69f*haze)
                Color4(1.38f*heat,.837f*heat,.616f*heat,1f)
            }
            glass -> Color4(1.27f+.62f*haze,.819f+.78f*haze,.472f+1.38f*haze,1f)
            else -> sky.aerial(haze,forward)
        }
        for(m in lit)m.setEmissiveColor(color)
        atmosphere=key
    }
}

/** Continuous low banks moving against distant ray-marched cloud layers. */
internal class SkyPassage(private val scene:Entity, private val spawn:(String,Entity)->Entity,
                          blueHour:Entity,resources:FlightResources) {
    companion object {
        val horizons=listOf("vesper","morning","tempest","golden","aurora","trench","volcano","corona","meridian")
    }
    private val shells=horizons.map { name ->
        if(name==horizons.first())blueHour else scene.node(name).apply {
            spawn(name,this)
            pose.setScaleVector(Vector3(410f))
            enabled=false
        }
    }
    private val paint=shells.map(::Pigment)
    private val banks=List(26) {
        spawn(if(it<13) "cirrus" else "squall",scene).also { it.enabled=false }
    }
    private val bankVisible=BooleanArray(banks.size)
    private var usedBanks=false
    private val discharge=StormDischarge()
    private val strike=DynamicSurface(resources,scene,"CloudDischarge",discharge.x.size,
        discharge.indices,240f,BlendingMode.ADD,sortBias=-12f).apply { entity.enabled=false }
    private var interrupted=false
    private val mist=MistBanks.load(scene,resources)
    private val pier=scene.node("Mooring")
    private val glints=DeckGlints(pier,resources)
    private val timbers=spawn("jetty",pier)
    private val pillars=spawn("underpier",pier)
    private val occupied=spawn("roost",pier)
    private val bare=spawn("landing",pier)
    private val passage=TernPassage()
    // PICO enumerates skin components on the active tree during binding.
    private val terns=scene.node("Terns")
    private val flock=spawn("terns",terns)
    private val flockRig=resources.own(CreatureRig(flock,"terns"),CreatureRig::resetPose).also { terns.enabled=false }
    private val plumage=Pigment(flock,1f,"terns")
    private val crossing=CloudCrossing()
    private val veil=DynamicSurface(resources,scene,"CloudVeil",CloudCrossing.POINTS,
        DynamicSurface.grid(CloudCrossing.COLS,CloudCrossing.ROWS),12f,BlendingMode.TRANSPARENT,sortBias=-3.6f)
    private var obscuring=false
    private var sky=0
    val horizon get()=sky
    // Directions correspond to the spherical scattering integrator's +Z
    // convention. In the Stage -Z is forward and the light travels towards us.
    private fun incoming(x:Float,y:Float)=attitude(atan2(x,-1f),-atan2(y,sqrt(1f+x*x)),0f)
    private val source=arrayOf(incoming(-.107f,-.081f),incoming(.54f,.215f),incoming(-.46f,.39f),
        incoming(.13f,.123f),incoming(-.78f,.225f),incoming(.37f,.68f),incoming(-.571f,.286f),
        incoming(-.65f,.52f),incoming(-.52f,.58f))
    var orientation=Quat(yAxis,0f)
        private set
    var lightFrame=source[0]
        private set
    var sunlight=lightFrame.rotateVector(zAxis)
        private set
    fun aerial(haze:Float,forward:Float):Color4 {
        val a=haze*daylight
        return when(sky) {
            8 -> Color4(.046f*a,.067f*a,.109f*a,1f)
            0 -> Color4((.022f+.072f*forward)*a,(.044f+.032f*forward)*a,.105f*a,1f)
            1 -> Color4((.167f+.279f*forward)*a,(.265f+.103f*forward)*a,(.372f-.137f*forward)*a,1f)
            2 -> Color4((.017f+.032f*forward)*a,(.041f+.051f*forward)*a,(.071f+.059f*forward)*a,1f)
            3 -> Color4((.284f+.259f*forward)*a,(.156f+.143f*forward)*a,(.23f-.042f*forward)*a,1f)
            4 -> Color4((.047f+.091f*forward)*a,(.107f+.059f*forward)*a,(.147f+.045f*forward)*a,1f)
            5 -> Color4(.0026f*a,.022f*a,.033f*a,1f)
            6 -> Color4(.106f*a,.039f*a,.023f*a,1f)
            7 -> Color4(.028f*a,.068f*a,.128f*a,1f)
            else -> Color4(.143f*a,.154f*a,.171f*a,1f)
        }
    }
    private var age=0f
    private var transit=0f
    var bolt=0f
        private set
    var pierVisible=false
        private set
    var daylight=0f
        private set
    var redLight=1f
        private set
    var greenLight=1f
        private set
    var blueLight=1f
        private set
    private var px=0f
    private var py=0f
    private var pz=0f
    var nearLamp=Vector3.ZERO
        private set
    var farLamp=Vector3.ZERO
        private set
    private var ox=0f
    private var oy=0f

    fun update(g:Game,dt:Float,lumi:LightField,head:Vector3?) {
        age+=dt
        val menu=g.phase==GamePhase.TITLE
        val t=g.time
        val portrait=g.phase==GamePhase.LOST||g.phase==GamePhase.WON
        val dock=(menu||t<=27.7f)&&!portrait
        pier.show(dock)
        pierVisible=dock
        if(dock) {
            // The baked projection shares the deck UVs. Swap the two
            // surfaces only as the rider pushes off after the pass.
            val anchored=menu||t<24f
            // Only the across-harbour view looks beneath the cap beams.
            pillars.show(g.harbourPass)
            occupied.show(anchored)
            bare.show(!anchored)
            val f=smoothStep(0f,14f,t)
            val launch=smoothStep(24f,27.7f,t)
            val mount=g.dragon
            px=if(anchored)mount.x else GameFlight.dockX(f)
            // The joists take the launch load just before the feet leave.
            val yieldY=.008f*window(t,23.62f,24.12f,24.30f,25.45f)
            py=(if(anchored)mount.y else GameFlight.dockY(f))-GameFlight.TOE_DROP*GameFlight.DOCK_SIZE*.5f-launch*1.2f-yieldY
            pz=if(anchored)mount.z else GameFlight.dockZ(f)+launch*5.4f
            val yaw=if(anchored)mount.yaw else GameFlight.dockYaw(f)
            val rot=Quat(yAxis,yaw-GameFlight.dockYaw(0f))
            val deck=Vector3(px,py,pz)+rot.rotateVector(Vector3(0f,0f,-.095f))
            pier.pose.setPosition(deck).setQuaternion(rot)
            val p=.68f+.037f*sin(6.1f*age)+.057f*cos(age*3.4f)
            val eye=if(anchored && head!=null && head.x in -256f..256f &&
                head.y in -256f..256f && head.z in -256f..256f)
                rot.conjugate().rotateVector(scene.convertPositionFrom(head,null)-deck)
            else null
            glints.update(eye,p)
            farLamp=deck+rot.rotateVector(Vector3(1.595f,.492f,-.56f))
            nearLamp=deck+rot.rotateVector(Vector3(-.457f,.111f,.935f))
            with(farLamp){ lumi.flame(x,y,z+.055f,.36f,p) }
            with(nearLamp){ lumi.flame(x,y,z+.063f,.29f,p) }
        }
        val storm=g.storm
        val dawn=g.dawn
        val flight=!menu&&!portrait
        val cut=when {
            menu->0
            portrait->if(g.phase==GamePhase.WON)8 else 2
            t>=2030f->8
            t>=1770f->7
            t>=1550f->6
            t>=1200f->5
            t>=997f->4
            g.harbourPass->3
            t in 99f..105f || t in 797f..804f->3
            t in 546.88f..780f || t in 905f..925f || t>=965f->3
            t in 539f..<546.88f->2
            dawn<.5f->0
            storm>=.5f->2
            else->1
        }
        if(sky!=cut) {
            shells[sky].enabled=false
            sky=cut
            shells[sky].enabled=true
        }
        val whenNear=window(t,13.48f,13.99f,14.05f,14.72f)+window(t,23.53f,23.99f,24.02f,24.6f)
        val breakCloud=CloudCrossing.rising(t)
        val deep=window(t,152.9f,155.46f,155.64f,158.52f)
        val early=window(t,34.46f,36.97f,37.12f,39.92f)
        // A short cut through the arch's sunlit cloud hides the two shell
        // changes. Clear the view before the next flock enters locking range.
        val canyon=window(t,98.32f,98.93f,99.06f,99.83f)+window(t,104.26f,104.94f,105.07f,105.68f)
        val sunset=window(t,98.14f,99f,104.8f,105.67f)+window(t,796f,797f,804f,805f)
        val late=window(t,903f,905f,905.2f,910f)
        val report=window(t,760.5f,765f,777.6f,780.75f)
        val impact=window(t,489.34f,489.56f,489.63f,490.88f)
        val gap=if(t>780f && t<966f) {
            max(max(1-abs(dawn-.5f)*2,1-abs(storm-.5f)*2),
                max(smoothStep(1.6f,0f,abs(t-925f)),smoothStep(1f,0f,abs(t-965f))))
        } else 0f
        // Bridges occur as the flight breaks a cloud deck, dives below the
        // surface, or ascends out of a shaft. No camera roll or snapping yaw.
        val ice=window(t,993.4f,996.92f,997.15f,1001.3f)
        val submerge=window(t,1198.37f,1199.96f,1200.12f,1203.3f)
        val eruption=window(t,1547f,1549.92f,1550.1f,1553.9f)
        val climb=window(t,1768.27f,1769.94f,1770.12f,1771.86f)
        val ash=window(t,2026f,2029.93f,2030.12f,2034.1f)
        val tStorm=(t+1.35f)%9.63f
        bolt=if(flight) storm*(window(tStorm,0f,.084f,.128f,.47f)+
            .38f*window(tStorm,.52f,.57f,.62f,.91f)) else 0f
        val fleet=window(t,13.91f,14.24f,23.77f,24.05f)
        val skyLight=when(sky){
            8->.93f
            7->.978f+.029f*sin(.38f*t)
            6->.897f+.044f*cos(t*1.57f)
            5->.88f+.1f*cos(.49f*t)
            4->.91f
            3->if(g.harbourPass).759f else 1.069f
            2->1.12f+bolt*.89f
            1->1.147f-deep*.565f
            else->1.038f
        }
        paint[sky].shade(skyLight*(1+.038f*storm+.12f*sunset),
            skyLight*(1+.018f*storm-.355f*sunset-.108f*fleet),skyLight*(1-.018f*storm-.598f*sunset-.085f*fleet))
        daylight=(.62f+.38f*dawn)*(1-.18f*storm)+.42f*bolt
        // Baked vertex shading gives the volume, a shared light grade makes every
        // material respond to the same shafts, underwater attenuation and eruptions.
        val shaft=sin(.86f*t+.42f*sin(t*2.7f))
        val flash=sin(.91f*t)+.48f*sin(t*2.72f)+.29f*cos(t*4.73f)
        when(sky) {
            4 -> {redLight=.76f; greenLight=.98f; blueLight=1.13f; daylight=.93f+.07f*shaft}
            5 -> {redLight=.37f+.047f*shaft; greenLight=.93f; blueLight=1.1f; daylight=.72f+.134f*shaft}
            6 -> {redLight=1.154f; greenLight=.879f; blueLight=.749f; daylight=.846f+.08f*flash}
            7 -> {redLight=1.043f; greenLight=.978f; blueLight=1.07f; daylight=.92f+.031f*flash}
            8 -> {redLight=.968f; greenLight=1.01f; blueLight=1.021f; daylight=.941f+.034f*shaft}
            else -> {
                redLight=1-.008f*storm+.16f*sunset
                greenLight=1+.019f*storm-.15f*sunset
                blueLight=1+.009f*storm-.34f*sunset
            }
        }
        // The reference uses a rolling chase camera. Keep the viewer inertial;
        // only the distant haze and the independent flyer follow the dive.
        val yaw=when(sky) {
            0->.028f*sin(.048f*age)
            1->.18f*sin(.21f*t)+.08f*cos(.39f*t)
            2->.156f*sin(.042f*t)+.052f*cos(.134f*t)
            4->.042f*sin(.091f*t)+.026f*cos(.25f*t)
            5->.153f*sin(.056f*t)+.046f*cos(.157f*t)
            6->.071f*sin(.16f*t)
            7->.15f*sin(.16f*t)*smoothStep(1880f,1830f,t)
            8->-.026f*(t-2030f)+.08f*sin(t*.14f)
            else->.14f+.16f*sin(.12f*t)+.59f*sunset
        }
        val pitch=when(sky) {
            0->.035f+.34f*g.dive
            1->.038f+.051f*sin(t*.58f)
            2->-.045f+.11f*sin(t*.34f)
            4->.011f*sin(.37f*t)+.12f*g.dive
            5->.018f*cos(.19f*t)+.102f*g.dive
            6->.027f*sin(.19f*t)+.096f*g.dive
            7->-.023f-.111f*smoothStep(1840f,1880f,t)+.017f*sin(.11f*t)
            8->-.027f-.19f*window(t,2060f,2080f,2086f,2098f)
            else->.024f+.18f*window(t,548f,553f,564f,575f)+.044f*sin(t*.117f)
        }
        orientation=attitude(yaw,pitch,0f)
        shells[sky].pose.setQuaternion(orientation)
        lightFrame=orientation*source[sky]
        sunlight=lightFrame.rotateVector(zAxis)
        val crossingBirds=passage.update(g)
        terns.show(crossingBirds)
        if(crossingBirds) {
            terns.pose.setPosition(Vector3(passage.x,passage.y,passage.z))
                .setQuaternion(attitude(passage.yaw,passage.pitch,passage.roll))
                .setScaleVector(Vector3(passage.scale))
            flockRig.terns(passage)
            val light=(.56f+.44f*daylight)*(if(sky==3)1.16f else 1f)
            plumage.shade(light*redLight,light*greenLight,light*blueLight)
        }
        val layered=mist?.update(g,sky,lightFrame,bolt,lumi.fires)==true
        if(discharge.update(t,tStorm,bolt,g.aimX*Game.SLOPE_X,g.aimY*Game.SLOPE_Y,flight && storm>0f)) {
            // A busy upload slot must not turn one continuous pulse into a strobe.
            strike.entity.show(!interrupted)
            val accepted=strike.flush {
                with(discharge) {
                    for(i in x.indices) strike.point(i,x[i],y[i],z[i],
                        DynamicSurface.rgba(red[i],green[i],blue[i]))
                }
            }
            if(!accepted) {
                interrupted=true
                strike.entity.show(false)
            }
        } else {
            interrupted=false
            strike.entity.show(false)
        }
        transit=(transit+dt*if(flight) (1.4f+g.speed*.78f) else .3f)%130f
        val fallback=!layered && flight && t>26f && !g.showReport && sky!=5
        // The bank owner is the only writer. Clear once after the fallback
        // and avoid asking the engine about 26 dormant billboards thereafter.
        if(fallback || usedBanks) banks.forEachIndexed { n,e ->
            val i=n%13
            val u=(transit+i*10f)%130f
            val shade=sky==2 || sky==0 || sky==6 || sky==7 || sky==8
            val fog=fallback && shade==(n>=13) && u<121f
            if(bankVisible[n]!=fog) {
                e.enabled=fog
                bankVisible[n]=fog
            }
            if(fog) {
                val m=i%5
                val s=if(i%2==0) 1 else -1
                val w=(27f+3f*(i%6))*smoothStep(0f,12f,u)*smoothStep(121f,105f,u)
                val center=m==1 || m==3
                val x=s*(if(center) 6f else 22f)+2f*sin(i+age*.17f)
                val height=when(sky) {
                    3,8->-13.8f
                    4->if(i%2==0)-18f else -12f
                    6,7->if(center)-18.1f else 13.7f
                    else->if(m==3) 13.7f else if(center) -12.8f else -6.2f+2.1f*m
                }
                e.pose.setPosition(Vector3(x,height+g.dive*7.8f+1.33f*cos(i+age*.25f),u-130f))
                    .setScaleVector(Vector3(max(.001f,w)))
            }
        }
        usedBanks=fallback
        val red=g.lastHurt*.20f
        val white=max(max(breakCloud,late),ice)
        val amber=max(max(early,canyon),max(impact*.39f,max(eruption,climb)))
        val black=max(max(whenNear,max(report*.95f,deep)),max(ash,submerge))
        val fade=if(flight) max(max(white,amber),max(max(black,gap*.83f),red)) else 0f
        veil.entity.show(fade>.002f)
        if(fade>.002f) {
            val medium=when(fade) {
                red -> CloudCrossing.Medium.HIT
                black -> if(submerge>.001f)CloudCrossing.Medium.WATER else CloudCrossing.Medium.NIGHT
                amber -> CloudCrossing.Medium.WARM
                else -> CloudCrossing.Medium.COLD
            }
            // The tail and scarf can reach farther back than the centre of
            // the passing bank. Integrate the front mist over these too.
            // Render before the two UI planes (the deck is 2.65m from the
            // eye) so transparent controls cannot punch holes through it.
            val full=medium!=CloudCrossing.Medium.HIT
            if(full!=obscuring) {
                veil.material.setDepthTest(!full)
                obscuring=full
            }
            val accepted=veil.flush {
                crossing.update(t,fade,medium)
                with(crossing) {
                    for(k in x.indices)veil.point(k,x[k],y[k],z[k],color[k])
                }
            }
            if(!accepted)veil.entity.show(false)
        }
    }
}
