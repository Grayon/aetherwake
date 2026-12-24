package io.aetherwake.sky.content

import kotlin.math.*

/**
 * Secondary rider inside the dragon skin. Coordinates are Y-up, -Z forward.
 * The saddle and stirrups are in bind space. Control points 26..41 are
 * generated in tools/animation/skin.py, parented to Keel00 (not each other).
 * Keep all response state here so off-device sampling sees the same motion.
 */
internal class RiderMotion {
    companion object { const val JOINTS=42 }

    // Exact underdamped response for a constant input over the frame. A
    // discontinuity in the target changes acceleration but never position.
    private class Axis(val decay:Float,val frequency:Float) {
        var x=0f
        var velocity=0f
        fun step(goal:Float,dt:Float) {
            val a=x-goal
            val b=(velocity+decay*a)/frequency
            val e=exp(-decay*dt)
            val c=cos(frequency*dt)
            val s=sin(frequency*dt)
            val next=e*(a*c+b*s)
            velocity=e*frequency*(b*c-a*s)-decay*next
            x=next+goal
        }
    }
    private val seat=Axis(9.8f,9.7f)
    private val bend=Axis(7.8f,8.9f)
    private val sideLoad=Axis(5.8f,5.8f)
    private val shoulders=Axis(7.2f,6.0f)
    private val glance=Axis(8.5f,5.8f)
    private val horizon=Axis(8.2f,5.4f)
    private val brace=Axis(12f,10f)
    private val reach=Axis(8f,3.4f)
    private var aimX=0f
    private var aimY=0f
    private var draw=0f
    private var flinch=0f
    private var meet=0f
    private var ready=0f
    private var lead=0f
    private var bow=0f
    private var pass=0f
    private var scan=0f
    private var rise=0f
    // The mount picks up the rider's cue a fraction of a second later.
    var neckYaw=0f
        private set
    var neckPitch=0f
        private set
    // Subtle, slowly lagged head-tip glance toward the sightline; never alters flight path.
    var dragonGlanceYaw=0f
        private set
    var dragonGlancePitch=0f
        private set
    private var previousCharge=0f
    private var recoil=0f
    var blink=0f
        private set
    val openHand get()=smoothStep(.064f,.72f,reach.x)

    private fun interval(t:Float,a:Float,b:Float,c:Float,d:Float)=
        smoothStep(a,b,t)*smoothStep(d,c,t)

    /** Pilot and spectator deliver the same local aim, lock and story cues.
     * No dependency on the headset, render clock or Android. */
    fun watch(t:Float,x:Float,y:Float,charge:Float,hurt:Float,eye:Float,focus:Boolean) {
        val tracking=if(focus||charge>0f)1f else .63f
        aimX=x*tracking
        aimY=y*tracking
        draw=charge
        flinch=hurt
        // The rider turns to the rising brow on the right, lifts to the spout,
        // and lets his gaze travel left with the amber pupil. Use story time
        // here so a long wait on the title never changes the cue.
        pass=interval(t,14f,15.9f,22.65f,23.86f)
        scan=pass*(-1.04f+.79f*smoothStep(17.41f,22.12f,t))
        rise=pass*(-.21f+.402f*smoothStep(15.4f,18.8f,t)-
            .145f*smoothStep(19f,22.54f,t))
        neckYaw=pass*(-.37f+.288f*smoothStep(17.9f,22.54f,t))
        neckPitch=pass*(-.078f+.264f*smoothStep(15.88f,19.28f,t)-
            .15f*smoothStep(19.8f,22.6f,t))
        // Before pushing off the pier the rider shortens the reins. He
        // shifts forward again a moment before each committed dive.
        ready=interval(t,22.74f,23.8f,24.12f,25.37f)+
            interval(t,156.06f,157f,157.5f,159.88f)+interval(t,404f,405f,405.8f,407.9f)+
            interval(t,487.6f,489.36f,489.76f,491.9f)
        // Offer a hand on the two long eye passes, not during combat or
        // the short cutaways where there is no time to retrieve a rein.
        meet=eye*(interval(t,263.6f,267.1f,271.74f,275.1f)+
            interval(t,593.04f,597.05f,602.16f,607.35f))
        bow=eye
    }

    fun advance(dt:Float,m:FlightMotion) {
        val t=m.clock
        val rest=m.perch
        val flight=1f-rest
        val breath=sin(3.11f*t+.42f*sin(1.41f*t))
        val cycle=t%13.87f
        // Short close, slower reopening. Irregular intervals include one
        // double blink. During a sudden hit the eyelids close reflexively.
        val blinkTime=t%19.71f
        val beat=when {
            blinkTime<3.9f -> 1.72f
            blinkTime<6.6f -> 5.48f
            blinkTime<10.8f -> 9.74f
            blinkTime<14.34f -> 13.95f
            blinkTime<15.8f -> 14.37f
            else -> 17.63f
        }
        blink=max(interval(blinkTime-beat,0f,.072f,.108f,.246f),
            interval(1f-flinch,0f,.144f,.26f,.71f))
        // A look down at the buckle, out over the harbour, then at the
        // mount. Separate eye, shoulder and pelvis delays are intentional.
        val inspect=interval(cycle,.7f,1.64f,2.31f,3.32f)*(1f-pass)
        val search=interval(cycle,3.02f,4.43f,6.32f,7.6f)
        val listen=interval(cycle,8.08f,8.66f,10.03f,11.36f)
        val look=rest*(.35f*inspect+(1f-pass)*(-1.16f*search+.79f*listen)+scan)
        val exert=m.beat*flight
        val stroke=sin(m.phase-.88f)*exert
        val lift=4f*rest*flight
        val landing=m.lean.coerceIn(-.93f,.68f)
        val tighten=if(previousCharge>.08f&&draw==0f)previousCharge else 0f
        recoil=max(tighten,recoil*exp(-dt*7.7f))
        previousCharge=draw
        reach.step(meet,dt)
        brace.step((draw+.59f*ready-.6f*recoil).coerceIn(-.6f,1f),dt)
        lead=m.lead
        val glanceRate=1f-exp(-2.6f*dt)
        dragonGlanceYaw+=((-.075f*aimX*flight).coerceIn(-.075f,.075f)-dragonGlanceYaw)*glanceRate
        dragonGlancePitch+=((.050f*aimY*flight).coerceIn(-.050f,.050f)-dragonGlancePitch)*glanceRate
        // Rider torso weight follows real dragon bank/turn G-load, never target-lock aim jumps.
        val side=(.69f*lead+.42f*m.turn+.23f*look).coerceIn(-1f,1f)
        // Feet press against the stirrups on a bank. A positive vertical
        // acceleration compresses the hips, then they rise in the recovery.
        seat.step((.88f*lift+.39f*exert-.76f*stroke+.46f*abs(side)+.43f*m.dive+
            .22f*ready+.17f*rest*inspect+.072f*breath).coerceIn(-.37f,1.32f),dt)
        bend.step((.136f*rest-.219f*inspect*rest-.292f*ready-.143f*lift+
            .133f*stroke-.075f*exert-.409f*m.dive-.19f*landing-
            .097f*abs(side)-.096f*brace.x+.193f*bow+.142f*recoil-
            .168f*flinch+.032f*breath+.025f*sin(t*1.75f)).coerceIn(-.54f,.25f),dt)
        sideLoad.step(.248f*side-.106f*(m.turn-m.wake)+.081f*reach.x+
            .046f*flinch+.026f*rest*sin(1.56f*t),dt)
        shoulders.step(.304f*side+.269f*look-.055f*aimX+.176f*reach.x+
            .064f*brace.x+.054f*exert*sin(m.phase+.16f)+.038f*sin(1.45f*t),dt)
        glance.step((look+.672f*lead-.58f*aimX+.413f*bow+
            .079f*sin(1.61f*t)+.059f*sin(t*.81f)).coerceIn(-1.22f,1.22f),dt)
        horizon.step((.436f*aimY-.548f*landing-.169f*m.dive-.092f*ready+.19f*bow-
            .42f*inspect*rest+(.149f*search*(1f-pass)+rise)*rest-.14f*flinch+.048f*sin(2.21f*t)-
            .066f*stroke).coerceIn(-.55f,.51f),dt)
    }

    fun pose(j:Array<Joint>,m:FlightMotion) {
        val hips=j[26]
        val knot=j[27]
        val chest=j[28]
        val skull=j[29]
        val weight=sideLoad.x
        val pitch=bend.x
        val yaw=shoulders.x
        val spring=seat.x.coerceIn(-.36f,1.39f)
        val shift=-.0135f*weight
        hips.at(hips.bx+shift,hips.by+.0059f*spring,hips.bz-.0027f*spring+.005f*pitch)
            .turn(.21f*yaw,.64f*pitch,.49f*weight)
        chest.fixed(hips).turn(yaw,pitch,weight)
        knot.fixed(chest).turn(yaw,pitch,weight)
        // The knot belongs to the jacket. The skull turns on its own pivot
        // inside the collar. Counter-roll mostly at the neck, not at the hips.
        skull.fixed(knot).turn(glance.x,.21f*pitch+horizon.x,
            .29f*weight-.385f*m.turn-.052f*m.bankRate.coerceIn(-1f,1f))
        arm(j,m,30,-1f,chest,reach.x.coerceIn(0f,1f))
        arm(j,m,36, 1f,chest,0f)
    }

    private fun arm(j:Array<Joint>,m:FlightMotion,i:Int,s:Float,chest:Joint,offer:Float) {
        val root=j[i].fixed(chest)
        val elbow=j[i+1]
        val hand=j[i+2]
        val fingers=j[i+3]
        val strap=j[i+4]
        val hem=j[i+5]
        val t=m.clock
        val inside=-s*lead
        val pull=.63f*inside+.59f*brace.x+.57f*bend.x-.34f*m.dive+
            .19f*m.beat*cos(m.phase-.53f*s)+.12f*sin(1.83f*t+.57f*s)
        // Tighten the inside rein. Release some length on the opposite side.
        val gripX=hand.bx-.0046f*m.turn+s*(.0017f*brace.x+.0017f*pull)
        val gripY=hand.by+.006f*pull+.0028f*seat.x+.009f*bend.x+.0013f*sin(2.1f*t+s)
        val gripZ=hand.bz+.0104f*pull+.013f*bend.x-.0043f*m.dive
        val out=smoothStep(.015f,.995f,offer)
        val arc=4f*out*(1f-out)
        // Scapular protraction: the reaching arm slides around the ribs.
        // This carries the upper sleeve out from under the raised collar.
        root.at(root.x+s*.0041f*out,root.y-.0011f*out,root.z-.0037f*out)
        val x=gripX+(root.x+s*(.043f+.0037f*sin(t*2.1f))-gripX)*out+s*.013f*arc
        val y=gripY+(root.y+.031f+.0061f*sin(2.24f*t)-gripY)*out+.014f*arc
        val z=gripZ+(root.z-.029f+.0019f*cos(2.5f*t)-gripZ)*out-.012f*arc

        // Closed-form two-bone IK. Project a pole behind and out from the
        // elbow onto the plane perpendicular to shoulder -> grip. Clamping
        // the reach before finding the elbow keeps both segments inextensible.
        val a=length(root,elbow)
        val b=length(elbow,hand)
        val dx=x-root.x;val dy=y-root.y;val dz=z-root.z
        val distance=sqrt(dx*dx+dy*dy+dz*dz).coerceAtLeast(1e-7f)
        val d=distance.coerceIn(abs(a-b)+.012f,.976f*(a+b))
        val ux=dx/distance;val uy=dy/distance;val uz=dz/distance
        val ax=s*(.51f+.29f*m.dive+.12f*brace.x-.27f*out)
        val ay=-.64f-.27f*out
        val az=.68f+.23f*bend.x
        val dot=ax*ux+ay*uy+az*uz
        val px=ax-dot*ux;val py=ay-dot*uy;val pz=az-dot*uz
        val along=(a*a-b*b+d*d)/(2f*d)
        val radial=sqrt(max(0f,a*a-along*along)/max(1e-8f,px*px+py*py+pz*pz))
        elbow.at(root.x+along*ux+radial*px,root.y+along*uy+radial*py,root.z+along*uz+radial*pz)
        hand.at(root.x+d*ux,root.y+d*uy,root.z+d*uz)
        aimBone(root,elbow)
        aimBone(elbow,hand)
        val soften=out*(.94f+.06f*cos(1.84f*t))
        val yaw=.12f*lead-1.247f*s*soften
        val pitch=.144f*pull+.12f*bend.x+.941f*soften+.153f*arc
        val roll=-s*(.093f*brace.x+.238f*soften)+.093f*inside
        hand.turn(yaw,pitch,roll)
        fingers.fixed(hand).turn(yaw-s*.092f*openHand,pitch+.034f*openHand,roll)

        // Slack leather falls to the saddle after release. Reacquire the
        // grip continuously on return. Both pivots coincide while holding.
        val slack=smoothStep(.002f,.264f,offer)
        strap.at(hand.x+slack*(strap.bx+.002f*s-hand.x),
            hand.y+slack*(strap.by-.022f-hand.y),hand.z+slack*(strap.bz+.019f-hand.z))
            .turn(yaw*(1f-slack),pitch*(1f-slack),roll*(1f-slack))

        val breeze=(1f-m.perch)*(.33f+.4f*m.dive+.26f*m.beat+.094f*inside)
        val wave=sin(t*8.61f+.53f*s)+.52f*sin(t*13.1f+.91f*s)+.52f*sin(m.phase+.34f*s)
        hem.fixed(j[26]).turn(.18f*m.wake+.05f*breeze*wave,
            -.064f-breeze*(.231f+.093f*wave),.086f*s*breeze*wave+.26f*sideLoad.x)
    }

    private fun length(j:Joint,k:Joint):Float {
        val x=k.bx-j.bx;val y=k.by-j.by;val z=k.bz-j.bz
        return sqrt(x*x+y*y+z*z)
    }
    private fun aimBone(j:Joint,k:Joint) {
        // Shortest-arc rotation from the bind segment to the solved one.
        val ax=k.bx-j.bx;val ay=k.by-j.by;val az=k.bz-j.bz
        val bx=k.x-j.x;val by=k.y-j.y;val bz=k.z-j.z
        val x=ay*bz-az*by;val y=az*bx-ax*bz;val z=ax*by-ay*bx
        val w=ax*bx+ay*by+az*bz+sqrt((ax*ax+ay*ay+az*az)*(bx*bx+by*by+bz*bz))
        val inv=1f/sqrt((x*x+y*y+z*z+w*w).coerceAtLeast(1e-18f))
        j.qx=x*inv;j.qy=y*inv;j.qz=z*inv;j.qw=w*inv
    }
}
