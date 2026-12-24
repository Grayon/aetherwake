package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.light.ShadowFaceCullingMode
import com.pico.spatial.core.ecs.light.ShadowProjectionType
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.*
import kotlin.math.*

/**
 * The GLBs carry a low-cost inspection material. Replace it once, on the
 * instance, retaining its albedo and baked contact shadows. Fine response
 * maps are shared by all instances, including both wings and the ship halves.
 */
internal class Relighting(scene:Entity) {
    private val cool=Color4(.473f,.692f,1f,1f)
    private val meridian=Color4(.86f,.735f,.661f,1f)
    private val sunset=Color4(1f,.521f,.263f,1f)
    private val amber=Color4(1f,.483f,.154f,1f)
    private val flame=Color4(1f,.272f,.056f,1f)
    private val spark=Color4(.22f,.71f,1f,1f)
    private val key=scene.node("Cloud skylight")
    private val back=scene.node("Horizon light")
    private val lamp=scene.node("Hurricane lamp")
    private val mast=scene.node("Rail lantern")
    private val flash=scene.node("Wake light")
    private val impact=scene.node("Blast reflection")
    private val fill=DirectionalLightComponent(cool,1230f,false)
    // The rider, mount and the two membranes share one near shadow map.
    // The 410 m sky, translucent particles and deep scenery never cast into it.
    private val rim=DirectionalLightComponent(sunset,2010f,true).apply {
        shadowProjectionType=ShadowProjectionType.Auto(maximumDistance=5.45f)
        shadowFaceCullingMode=ShadowFaceCullingMode.NONE
        shadowDepthBias=.003f
    }
    private val oil=PointLightComponent(amber,9450f,2.52f)
    private val wick=PointLightComponent(amber,1390f,2.23f)
    private val blast=PointLightComponent(amber,0f,6.4f)
    private val recoil=PointLightComponent(flame,0f,16f)
    private val surfaces=ArrayList<PhysicallyBasedMaterial>()
    private val wings=Array(2){ArrayList<PhysicallyBasedMaterial>(1)}
    private val transmission=WingIrradiance()
    private val shadow=KunShadow()
    private var eclipse=0f
    private var skyBounce=0f
    private var wideShadow=false
    private var bounceTint = -1
    private var reflectingSky=false
    private val lastFilter=IntArray(2){-1}
    private val corneas=ArrayList<PhysicallyBasedMaterial>(1)
    private var reflection=-1
    private val rider=ArrayList<PhysicallyBasedMaterial>()
    private val maps=HashMap<String,TextureResource>()
    private fun texture(label:String,folder:String="flight")=maps.getOrPut("$folder/$label") {
        // A removed material binding drops a native reference. Keep shared
        // textures, including the inactive cornea variants, until close().
        val map=TextureResource.load("$folder/$label.png",LoadType.FROM_ASSETS,TextureCreateOption().apply {
            colorSpace=TextureColorSpace.RAW
        })
        withRollback({ map.close() }) { map.also { it.toGlobal() } }
    }

    // Flight and rig textures are bound by the initial pool. Warm the remaining
    // shared maps now so a missing sidecar cannot first surface in combat.
    fun prepare() {
        for(name in listOf("chain_steel","chain_flake","forge","temper","ignition"))texture(name,"air")
        for(name in listOf("quarry","pressure","scoria","slag","fissure","hammer","gilt"))texture(name,"abyss")
    }

    /** One actor may dress several clones before its last joint is validated. */
    fun <T> binding(build:()->T):T {
        val first=surfaces.size
        return withRollback({
            val added=surfaces.subList(first,surfaces.size).toList()
            surfaces.subList(first,surfaces.size).clear()
            wings.forEach { it.removeAll(added) }
            rider.removeAll(added)
            corneas.removeAll(added)
            added.releaseAll { it.close() }
        },build)
    }
    private val lampPosition=VectorState()
    private val mastPosition=VectorState()
    private val backRotation=VectorState()

    fun resetPoses() {
        lampPosition.invalidate()
        mastPosition.invalidate()
        backRotation.invalidate()
    }

    private var onPier=false
    private var glow=-1
    private var sunKey=-1L
    private var coldImpact=false
    private val lampDirection=attitude(-2.78f,-.29f,0f)
    init {
        key.components.set(fill)
        back.components.set(rim)
        lamp.components.set(oil)
        mast.components.set(wick)
        flash.components.set(blast)
        impact.components.set(recoil)
        key.pose.setQuaternion(attitude(.49f,-.77f,0f))
        back.pose.setQuaternion(lampDirection)
        lamp.enabled=false
        mast.enabled=false
        flash.enabled=false
        impact.enabled=false
    }

    fun dress(root:Entity,label:String) {
        val wing=label.startsWith("wing_")
        val hide=label=="dragon"
        val whale=label=="whale"
        val calf=label=="whale_far"
        val ship=label=="bow" || label=="stern" || label=="dreadnought" || label=="dreadnought_far"
        val iron=ship || label=="drone"
        val chain=label.startsWith("chain")
        val cannon=label=="missile" || label=="turret" || label=="cover" || label=="core" || label=="anchor" ||
            label=="wreck_plate" || label=="wreck_rib"
        val tower=label=="ruin" || label=="ruin_far"
        val stone=label=="island" || label=="arch" || label=="beacon" || tower ||
            label=="island_far" || label=="beacon_far"
        val pine=label=="island" || label=="arch" || label=="beacon"
        val glacier=label=="ice" || label=="ice_far"
        val volcano=label=="cinder" || label=="cinder_far"
        val bell=label=="jelly" || label=="jelly_far"
        val ray=label=="ray"
        val sun=label=="eclipse" || label=="eclipse_wheel"
        val relight=wing || hide || whale || calf || iron || cannon || chain || stone || glacier || volcano || bell || ray || sun
        fun replace(entity:Entity) {
            val model=entity.components[ModelComponent::class.java]
            if(model!=null && !wing && !hide)entity.components.set(DynamicShadowComponent(false,false))
            if(model!=null && relight)for((i,baked) in model.materials.toList().withIndex()) {
                if(baked !is UnlitMaterial)continue
                val mat=PhysicallyBasedMaterial.create(if(pine)BlendingMode.MASKED else BlendingMode.OPAQUE)
                surfaces.add(mat)
                if(pine)mat.setOpacityThreshold(.386f)
                mat.setCullingMode(if(chain)MaterialCullingMode.BACK else MaterialCullingMode.NONE)
                mat.setBaseColorTexture(baked.getBaseColorTexture())
                mat.setMetallic(when { chain->.56f;sun->.367f;cannon->.24f;iron||ray->.139f;stone||volcano->0f;else->.015f })
                mat.setRoughness(if(stone).883f else .996f)
                when {
                    wing -> {
                        mat.setRoughnessTexture(texture("ribs"))
                        mat.setNormalTexture(texture("crease"))
                        mat.setNormalScale(.38f)
                        mat.setEmissiveTexture(texture("sail"))
                        val side=if(label=="wing_l")0 else 1
                        wings[side].add(mat)
                        lastFilter[side]=-1
                        sunKey=-1L
                    }
                    hide -> {
                        mat.setRoughnessTexture(texture("mantle"))
                        mat.setNormalTexture(texture("scales"))
                        mat.setNormalScale(.56f)
                        rider.add(mat)
                        sunKey=-1L
                    }
                    calf -> {
                        // The calves use a different UV atlas from the adult.
                        mat.setRoughnessTexture(texture("fry_satin"))
                        mat.setNormalTexture(texture("fry_relief"))
                        mat.setNormalScale(.64f)
                        mat.setRoughness(.96f)
                    }
                    whale -> {
                        mat.setRoughnessTexture(texture("brine"))
                        mat.setNormalTexture(texture("hide"))
                        mat.setNormalScale(.47f)
                        // Load the corneal reflections before takeoff. Do not perform
                        // asset IO on the frame of the first return strike.
                        mat.setEmissiveTexture(texture("stroma"))
                        texture("squall")
                        texture("daybreak")
                        texture("nightglass")
                        corneas.add(mat)
                        reflection=-1
                    }
                    pine -> {
                        mat.setNormalTexture(texture("karst"))
                        mat.setNormalScale(.74f)
                        mat.setRoughnessTexture(texture("heather"))
                        mat.setRoughness(.94f)
                    }
                    tower && label=="ruin" -> {
                        mat.setNormalTexture(texture("quarry","abyss"))
                        mat.setNormalScale(.72f)
                    }
                    glacier -> mat.setRoughnessTexture(texture("pressure","abyss"))
                    volcano -> {
                        mat.setRoughness(1f)
                        mat.setNormalTexture(texture("scoria","abyss"))
                        mat.setNormalScale(if(label=="cinder_far").38f else .65f)
                        if(label=="cinder")mat.setRoughnessTexture(texture("slag","abyss"))
                        mat.setEmissiveTexture(texture("fissure","abyss"))
                    }
                    ray -> {
                        mat.setRoughness(.575f)
                        mat.setEmissiveTexture(texture("turbine","abyss"))
                    }
                    bell -> {
                        mat.setRoughness(.446f)
                        mat.setEmissiveTexture(texture("phosphor","abyss"))
                    }
                    sun -> {
                        mat.setRoughnessTexture(texture("hammer","abyss"))
                        mat.setNormalTexture(texture("gilt","abyss"))
                        mat.setNormalScale(.56f)
                    }
                    chain -> {
                        mat.setRoughness(1f)
                        mat.setRoughnessTexture(texture("chain_steel","air"))
                        mat.setNormalTexture(texture("chain_flake","air"))
                        mat.setNormalScale(.35f)
                    }
                    cannon -> {
                        mat.setRoughness(.96f)
                        mat.setNormalTexture(texture("forge","air"))
                        mat.setRoughnessTexture(texture("temper","air"))
                        mat.setNormalScale(.45f)
                        mat.setEmissiveTexture(texture("ignition","air"))
                    }
                    iron -> {
                        mat.setEmissiveTexture(texture("cabin"))
                        if(label=="dreadnought_far")mat.setRoughness(.739f)
                        else {
                            mat.setRoughnessTexture(texture("oxide"))
                            mat.setNormalTexture(texture("plate"))
                            mat.setNormalScale(.61f)
                        }
                    }
                }
                model.materials[i]=mat
            }
            entity.getChildren().forEach(::replace)
        }
        replace(root)
    }

    fun update(g:Game,sky:SkyPassage,clock:Float,fires:HullFires) {
        val dock=sky.pierVisible
        if(dock!=onPier) {
            // The same two lights follow hull fires away from the pier.
            resetPoses()
            lamp.show(dock)
            mast.show(dock)
            // These two local lights are never needed on deck and in battle
            // at the same time. Reset radius and colour before returning home.
            oil.attenuationRadius=if(dock)3.16f else 14.6f
            wick.attenuationRadius=if(dock)2.71f else 14.6f
            oil.color=if(dock)amber else flame
            wick.color=if(dock)amber else flame
            glow=-1
            onPier=dock
            sunKey=-1L
        }
        if(dock) {
            val flicker=.93f+.056f*cos(6.7f*clock)+.039f*cos(14.91f*clock)+.017f*sin(25f*clock)
            val lit=(flicker*31).roundToInt()
            if(lit!=glow) {
                oil.intensity=flicker*12450f
                wick.intensity=(2f-flicker)*2310f
                glow=lit
            }
            val near=sky.nearLamp
            val far=sky.farLamp
            lampPosition.write(near.x,near.y,near.z) { lamp.pose.setPosition(near) }
            mastPosition.write(far.x,far.y,far.z) { mast.pose.setPosition(far) }
        } else {
            reflection(lamp,oil,fires.fore)
            reflection(mast,wick,fires.aft)
        }
        val film=when {
            sky.horizon==8 -> 3
            sky.horizon==3 -> 2
            sky.horizon==2 && sky.bolt>.13f -> 1
            else -> 0
        }
        if(reflection!=film && corneas.isNotEmpty()) {
            val map=texture(when(film) { 3->"nightglass";2->"daybreak";1->"squall";else->"stroma" })
            for(lens in corneas)lens.setEmissiveTexture(map)
            reflection=film
        }
        val portrait=g.phase==GamePhase.WON || g.phase==GamePhase.LOST
        val eye=if(portrait).66f else g.eyePass
        val whale=if(dock && !g.harbourPass)null else g.objects.firstOrNull { it.kind==GameKind.WHALE && it.slot==0 }
        val sunray=sky.sunlight
        eclipse=if(whale==null)0f else shadow.amount(whale,g.dragon,sunray.x,sunray.y,sunray.z)
        skyBounce=when {
            g.harbourPass->.46f
            dock->0f
            portrait->.87f
            else->max(eye,GameKun.wide(g.time))
        }
        // Expand the near shadow frustum only while flying in formation.
        val extended=skyBounce>.015f || g.harbourPass
        if(extended!=wideShadow) {
            rim.shadowProjectionType=ShadowProjectionType.Auto(maximumDistance=if(extended)10.65f else 5.45f)
            wideShadow=extended
        }
        val rain=g.storm
        val prologue=g.harbourPass
        val sun=(sky.daylight*36).roundToLong() + ((sky.redLight*16).roundToLong() shl 8) +
            ((sky.blueLight*16).roundToLong() shl 15) + ((sky.greenLight*16).roundToLong() shl 22) +
            ((eye*24).roundToLong() shl 29) + ((rain*16).roundToLong() shl 35) +
            (sky.horizon.toLong() shl 40)+(if(prologue)1L shl 44 else 0L)+
            ((sky.bolt*15).roundToLong() shl 45)+((eclipse*31).roundToLong() shl 50)+
            ((skyBounce*31).roundToLong() shl 56)
        val direction=if(dock && !prologue)lampDirection else sky.lightFrame
        backRotation.write(direction.x,direction.y,direction.z,direction.w) { back.pose.setQuaternion(direction) }
        if(sunKey!=sun) {
            val daylight=sky.daylight
            fill.intensity=1230f*(if(dock)1.034f else (1.17f-.113f*rain+.19f*sky.bolt)*daylight)
            rim.intensity=2010f*(when {
                prologue->1.08f
                dock->1.36f
                sky.horizon==8 -> (1.91f+.29f*eye)*daylight
                sky.horizon==1 || sky.horizon==3 -> (1.87f+.46f*eye)*daylight
                else->(1.43f+.728f*rain+.394f*eye)*daylight
            })
            fill.color=fillColor(sky.horizon,dock,cool,meridian) {
                Color4((.62f+.098f*rain)*sky.redLight,
                    (.81f+.025f*rain)*sky.greenLight,(.98f-.053f*rain)*sky.blueLight,1f)
            }
            rim.color=when {
                dock->sunset
                sky.horizon==7 -> Color4(.57f,.861f,1.14f,1f)
                sky.horizon==8 -> Color4(.798f,.918f,1.01f,1f)
                else -> Color4((1-.188f*rain)*sky.redLight,
                    (.748f+.179f*rain)*sky.greenLight,(.496f+.435f*rain)*sky.blueLight,1f)
            }
            val v=if(dock)1.47f else 1.37f*(.81f+.22f*daylight+.19f*eye)
            // As the head takes the sun, favour the cool sky bounce over the
            // warm key. Only the rider and membranes are in that shadow.
            val penumbra=eclipse*skyBounce
            val tint=Color4(v*(1f-.226f*penumbra),v*(1f-.145f*penumbra),v*(1f+.034f*penumbra),1f)
            val wingTint=if(prologue)Color4(v*.727f,v*.619f,v*.531f,1f)
            else if(dock)Color4(v*.677f,v*.582f,v*.521f,1f) else {
                val shadow=1f-.223f*rain-.19f*penumbra
                Color4(v*.79f*shadow,v*.72f*shadow,v*.639f*shadow,1f)
            }
            for(mat in rider)mat.setBaseColor(tint)
            for(span in wings)for(mat in span)mat.setBaseColor(wingTint)
            sunKey=sun
        }
        reflections(g,dock,fires)
    }

    fun orientWings(rotation:com.pico.spatial.core.math.Quat,view:Pennant.View,sky:SkyPassage,
                    x:Float,y:Float,z:Float,scale:Float) {
        val f=transmission.local
        f.orient(rotation.x,rotation.y,rotation.z,rotation.w)
        val e=view.eye
        f.local(transmission.observer,(e.x-x)/scale,(e.y-y)/scale,(e.z-z)/scale)
        val q=if(sky.pierVisible && sky.horizon==0)lampDirection else sky.lightFrame
        f.local(transmission.source,2f*(q.x*q.z+q.w*q.y),2f*(q.y*q.z-q.w*q.x),
            1f-2f*(q.x*q.x+q.y*q.y))
    }

    fun transmit(i:Int,rig:CreatureRig,sky:SkyPassage,g:Game,perch:Float) {
        // Scatter more amber through the thin, backlit bays, independently
        // for each span. Blood vessels, fingers and claws stay opaque.
        val through=rig.transmission(transmission,if(i==0)-1f else 1f)
        val cool=sky.horizon==2 || sky.horizon==5 || sky.horizon==7
        val source=when(sky.horizon) {
            0->.16f
            8->.257f
            2->.098f+.12f*sky.bolt
            5->.116f
            3->.326f
            else->.244f
        }
        val airborne=(.034f+.145f*g.eyePass+.089f*skyBounce+.034f*sky.bolt+
            source*through*(1f-.721f*eclipse))*sky.daylight
        val anchored=if(g.harbourPass).148f+.053f*through*(1f-eclipse) else .137f
        val glow=airborne+(anchored-airborne)*perch
        val r=glow*sky.redLight
        val green=glow*(if(cool).504f else .332f)*sky.greenLight
        val b=glow*(if(cool).217f else .099f)*sky.blueLight
        val key=(r*211).roundToInt()+((green*384).roundToInt() shl 10)+((b*512).roundToInt() shl 20)
        if(key==lastFilter[i])return
        lastFilter[i]=key
        val filter=Color4(r,green,b,1f)
        for(mat in wings[i])mat.setEmissiveColor(filter)
    }

    private fun reflection(node:Entity,light:PointLightComponent,patch:HullFires.Reflection) {
        val active=patch.flux>100f
        node.show(active)
        if(active) {
            node.pose.setPosition(Vector3(patch.x,patch.y,patch.z))
            light.intensity=patch.flux
        }
    }

    // One local source at the impact, one soft bounce at the mount. A large
    // salvo costs the same number of lights as a single shot. The energy of
    // the strongest visible burst sets the exposure, independently of FPS.
    private fun reflections(g:Game,dock:Boolean,fires:HullFires) {
        var strongest=0f
        var source:GameObject?=null
        var brightest=0f
        var hit:GameObject?=null
        if(!dock)for(o in g.objects) {
            if(o.kind!=GameKind.BURST || o.age<0f || o.age>.72f)continue
            val dx=o.x-g.dragon.x
            val dy=o.y-g.dragon.y
            val dz=o.z-g.dragon.z
            val pulse=(1f-o.age/.72f)*o.flash
            val bounce=(1f-(dx*dx+dy*dy+dz*dz)/610f)*pulse
            if(bounce>strongest) { strongest=bounce;source=o }
            val energy=pulse*(.42f+min(o.size,8f)*.24f)
            if(energy>brightest) { brightest=energy;hit=o }
        }
        val bounce=source==null && skyBounce>.018f
        flash.show(source!=null || bounce)
        if(bounce!=reflectingSky) {
            if(!bounce)blast.color=if(coldImpact)spark else amber
            bounceTint=-1
            reflectingSky=bounce
        }
        // Return the same light to the hottest exposed breach between salvos.
        // Its position follows the hull even after the ship splits in two.
        val smouldering=!dock && fires.power*.36f>brightest
        impact.show(hit!=null || smouldering)
        if(hit!=null || smouldering) {
            val cold=!smouldering && g.time in 997f..<1550f
            if(cold!=coldImpact) {
                recoil.color=if(cold)spark else flame
                blast.color=if(cold)spark else amber
                coldImpact=cold
            }
            if(smouldering) {
                recoil.intensity=17712f*fires.power
                impact.pose.setPosition(Vector3(fires.x,fires.y,fires.z))
            } else if(hit!=null) {
                recoil.intensity=brightest*49200f
                impact.pose.setPosition(Vector3(hit.x,hit.y+.39f,min(-1.4f,hit.z+1.81f)))
            }
        }
        if(bounce) {
            // One of the two impact sources is free in this quiet pass.
            // A reflected strip along the far shoulder lifts the pale coat
            // and spar against the whale, with no glow drawn over the actor.
            val d=g.dragon
            val cold=when {
                g.phase==GamePhase.WON || g.time>=2030f -> .38f
                g.time>=997f -> 1f
                else -> max(eclipse,g.storm)
            }
            val index=(cold*31f).roundToInt()
            if(index!=bounceTint) {
                blast.color=Color4(1f-.25f*cold,.74f+.095f*cold,.468f+.517f*cold,1f)
                bounceTint=index
            }
            blast.intensity=(2460f+490f*cold)*skyBounce*(1f+.223f*eclipse)
            flash.pose.setPosition(Vector3(d.x-1.06f,d.y+1.57f,d.z-.47f))
        } else if(source!=null) {
            blast.intensity=3920f*strongest
            flash.pose.setPosition(Vector3((source.x+g.dragon.x)*.5f,(source.y+g.dragon.y)*.5f,
                max(g.dragon.z-4.8f,source.z)))
        }
    }

    fun close() {
        resetPoses()
        try {
            closeAll({ surfaces.releaseAll { it.close() } }, { maps.values.releaseAll { it.close() } })
        } finally {
            surfaces.clear()
            for(span in wings)span.clear()
            rider.clear()
            corneas.clear()
            maps.clear()
        }
    }
}
