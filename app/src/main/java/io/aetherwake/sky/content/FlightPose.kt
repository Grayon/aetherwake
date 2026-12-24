package io.aetherwake.sky.content

import kotlin.math.*

/**
 * A joint expressed in the bind frame. The same numerical path drives live
 * Spatial joints, the off-device pose review and the motion regression tests.
 * Angles are radians and rotations are right handed, in Y-X-Z order.
 */
internal class Joint(val bx:Float,val by:Float,val bz:Float) {
    var x=bx;var y=by;var z=bz
    var qx=0f;var qy=0f;var qz=0f;var qw=1f
    var sx=1f;var sy=1f;var sz=1f
    fun at(px:Float,py:Float,pz:Float):Joint {
        x=px;y=py;z=pz
        return this
    }
    fun turn(yaw:Float,pitch:Float,roll:Float):Joint {
        val a=.5f*yaw;val b=.5f*pitch;val c=.5f*roll
        val ca=cos(a);val cb=cos(b);val cc=cos(c)
        val sa=sin(a);val sb=sin(b);val sc=sin(c)
        qx=ca*sb*cc+sa*cb*sc
        qy=sa*cb*cc-ca*sb*sc
        qz=ca*cb*sc-sa*sb*cc
        qw=ca*cb*cc+sa*sb*sc
        return this
    }
    fun followSpar(lead:Joint,twist:Float,compression:Float) {
        val a=sin(twist*.5f)
        val b=cos(twist*.5f)
        at(lead.x,lead.y,lead.z)
        qx=lead.qw*a+lead.qx*b
        qy=lead.qy*b+lead.qz*a
        qz=lead.qz*b-lead.qy*a
        qw=lead.qw*b-lead.qx*a
        sz=compression
    }
    // Parallel transport to the next station. Use the normalized mean rotation
    // of adjacent stations to avoid artificially shortening a sharply bent wrist.
    fun after(p:Joint):Joint {
        val sign=if(qx*p.qx+qy*p.qy+qz*p.qz+qw*p.qw<0f)-1f else 1f
        val a=qx+sign*p.qx
        val b=qy+sign*p.qy
        val c=qz+sign*p.qz
        val d=qw+sign*p.qw
        val s=2f/(a*a+b*b+c*c+d*d)
        val dx=bx-p.bx;val dy=by-p.by;val dz=bz-p.bz
        val ax=b*dz-c*dy;val ay=c*dx-a*dz;val az=a*dy-b*dx
        return at(p.x+dx+s*(d*ax+b*az-c*ay),
            p.y+dy+s*(d*ay+c*ax-a*az),p.z+dz+s*(d*az+a*ay-b*ax))
    }
    /** Stick to the rotated parent, for example at the nape. */
    fun fixed(p:Joint):Joint {
        val dx=bx-p.bx;val dy=by-p.by;val dz=bz-p.bz
        val ax=p.qy*dz-p.qz*dy;val ay=p.qz*dx-p.qx*dz;val az=p.qx*dy-p.qy*dx
        return at(p.x+dx+2*(p.qw*ax+p.qy*az-p.qz*ay),
            p.y+dy+2*(p.qw*ay+p.qz*ax-p.qx*az),
            p.z+dz+2*(p.qw*az+p.qx*ay-p.qy*ax))
    }
}

internal class FlightPose(val joints:Array<Joint>) {
    private fun chain(i:Int,start:Int,yaw:Float,pitch:Float,roll:Float) {
        val joint=joints[i].turn(yaw,pitch,roll)
        if(i>start)joint.after(joints[i-1])
    }

    /**
     * Shoulder initiates the lift. The radius collapses toward the body on
     * recovery, and the long outer digits unroll a fraction of a cycle later.
     * Roll input unloads the inside wing. The trailing web can change incidence
     * without taking the leading finger with it.
     */
    fun wing(m:FlightMotion,side:Float) {
        val beat=m.beat
        val t=m.clock
        val fold=m.perch
        val load=side*m.turn // negative on the inboard side
        val inner=max(0f,-load)
        val outer=max(0f,load)
        val roll=.205f*load+.055f*side*(m.lead-m.wake)
        val lift=(beat*(1f-.328f*inner+.154f*outer)+.053f*outer).coerceIn(0f,1.12f)
        val recovery=smoothStep(-.34f,.92f,cos(m.phase-.28f))
        val up=sin(m.phase)
        for(i in 1..14) {
            val u=abs(joints[i].bx)
            val elbow=smoothStep(.121f,.162f,u)
            val hand=smoothStep(.265f,.332f,u)
            val tip=smoothStep(.42f,.941f,u)
            val lag=.195f*elbow+.32f*hand+1.05f*tip
            // A shorter recovery on the inner wrist. The outer membrane
            // takes the load first and sheds it last as the animal levels.
            val lagLoad=side*(m.turn+(m.wake-m.turn)*tip)
            val phase=m.phase-lag+.042f*side+.184f*lagLoad*(.48f+.52f*hand)
            val power=(.62f+.145f*hand+.134f*tip)*sin(phase)
            val bend=recovery*(.40f*(1f-elbow)-.13f*elbow-.17f*tip)
            val trim=.082f-.13f*elbow+.065f*hand+.04f*tip+
                .033f*sin(t*2.14f-.53f*lag+.35f*side)
            val camber=inner*(.205f*(1f-elbow)-.126f*(elbow-hand)-.136f*tip)+
                outer*(.055f+.09f*tip)
            val reach=trim+lift*(power+bend)+roll*(.1f+.33f*tip)-m.dive*(.06f+.21f*tip)+camber
            val sweep=.033f+.58f*m.dive*(.451f+.81f*hand)+
                inner*(.062f+.166f*elbow+.131f*hand)-outer*(.011f+.081f*hand)+
                lift*(.25f*(1f-elbow)-.34f*(elbow-hand)+.41f*hand)*recovery
            val pitch=.025f+.21f*m.lean-.26f*lift*cos(phase)*u-.073f*tip+.099f*lagLoad*(.36f+.64f*tip)
            // Perch is a sculpted target in local mesh space. Do not double-fold
            // its wrist through the skeleton. Lift the radius briefly during the
            // unfurl so the tip clears the hips before the first power stroke.
            val flying=1f-fold
            val unfold=4f*fold*flying
            val crown=unfold*(.38f*elbow-.53f*tip)
            chain(i,1,-side*(sweep*flying+.17f*unfold*hand),pitch*flying,
                side*(reach*flying+crown))
            val twist=.31f*lift*cos(phase-.31f)+.124f*lagLoad*hand+m.dive*.2f+.09f*sin(3.2f*t-4.5f*u)+
                .067f*cos(9.7f*t-9.2f*u+.37f*up)
            val compression=1f-.071f*flying*recovery*beat
            joints[i+14].followSpar(joints[i],twist*flying,compression)
        }
    }

    fun dragon(m:FlightMotion) {
        val time=m.clock
        val fold=m.perch
        for(i in 1..12) {
            val u=(i-1)/11f
            val echo=m.wake+(m.rudder-m.wake)*smoothStep(.06f,.82f,u)
            val wave=(.109f+.159f*u)*sin(2.61f*time-4.8f*u)
            // Propagate the turn through the tail instead of rotating its
            // tip with the head. The wake persists during the reversal.
            val yaw=wave*(1f-.54f*fold)+(.56f*echo-.39f*(m.turn-echo))*(.65f+.35f*u)
            val pitch=.21f*sin(m.phase-3.64f*u)*m.beat+.14f*cos(time*1.42f-2.7f*u)
            chain(i,1,yaw*u,pitch*u-.06f*fold*u,.045f*sin(time-3.7f*u))
        }
        for(i in 13..17) {
            val a=smoothStep(13f,16f,i.toFloat())
            val lead=m.turn+(m.lead-m.turn)*(.55f+.65f*a)
            val seek=.158f*sin(.754f*time)-.096f*cos(1.439f*time)
            val glance=(1f-fold)*a*a
            val ahead=.38f*lead+.056f*sin(.837f*time)+
                glance*m.rider.dragonGlanceYaw+fold*(seek-.085f+m.rider.neckYaw)
            chain(i,13,a*ahead,
                a*(.045f*sin(time*1.54f)+.048f-.31f*m.lean-(.103f-m.rider.neckPitch)*fold+
                    .072f*abs(m.turn)+.031f*cos(m.phase-.83f)*m.beat)+
                    glance*m.rider.dragonGlancePitch,
                -.294f*a*m.turn+fold*.057f*sin(time*.78f))
        }
        for(side in 0..1) {
            val s=side*2f-1f
            val start=18+4*side
            val reach=.13f*sin(m.phase-1.7f)*m.beat+.09f*s*sin(m.bank)-.36f*m.dive
            // In projection a flying foot points aft. On alighting the hock
            // closes first, then the ankle turns and spreads the three claws.
            val heel=joints[start+2]
            val foot=joints[start+3]
            joints[start].turn(0f,.35f*reach*(1f-fold),0f)
            val knee=joints[start+1]
            knee.turn(0f,.54f*reach*(1f-fold)-.05f*fold,.06f*s*fold).after(joints[start])
            // One hind leg advances as the opposite one braces the hips.
            // Offset only across the deck. Keep sole height fixed.
            knee.at(knee.x+s*.007f*fold,knee.y,knee.z+s*.011f*fold)
            heel.turn(-s*fold*2.79f,reach*(1f-fold)+.555f*fold,.07f*s*fold)
            // Position the ankle from the shin, independently of foot pronation.
            val h=.172f*fold-reach*.52f*(1f-fold)
            val y=heel.by-knee.by;val z=heel.bz-knee.bz
            heel.at(knee.x+heel.bx-knee.bx+s*.012f*fold,knee.y+cos(h)*y+sin(h)*z,
                knee.z-sin(h)*y+cos(h)*z+s*.023f*fold)
            foot.fixed(heel).turn(-s*3.289f*fold,reach*(1f-fold)-.251f*fold,0f)
        }
        m.rider.pose(joints,m)
    }

    fun whale(t:Float,bank:Float) {
        // The caudal peduncle reverses only after the flukes change pitch.
        val a=.83f*t+.22f*sin(.43f*t)
        for(i in 1..11) {
            val s=(i-1)/10f
            val base=.39f*sin(a-2.3f*s)*smoothStep(.04f,.78f,s)
            val flex=.38f*cos(a-2.24f)*smoothStep(.65f,1f,s)
            chain(i,1,.105f*sin(a*.64f-s*3)*s,base+flex,.09f*sin(a-1.9f*s)*s)
        }
        for(side in 0..1) for(i in 0..5) {
            val s=i*.2f;val sign=side*2f-1f
            val drift=.22f*sin(a+.63f*sign-.94f*s)
            val start=12+side*6
            chain(start+i,start,sign*.088f*cos(a-.45f*s),.12f*sin(a-.4f*s),
                sign*(drift+.13f*s)+.12f*sin(bank))
        }
    }

    fun jelly(t:Float) {
        val pulse=sin(3.69f*t+.29f*sin(t*3.69f))
        joints[1].apply {
            sx=1f-.087f*pulse
            sz=sx
            sy=1f+.097f*pulse
        }
        for(i in 2..13) {
            val r=(i-2)/11f
            val a=t*2.46f-4.91f*r
            chain(i,2,.31f*r*sin(.53f*a+.76f),.21f*r*cos(a),r*.35f*sin(a+.83f))
        }
    }

    fun manta(t:Float,bank:Float) {
        for(k in 0..1) {
            val start=1+6*k
            val side=k*2f-1
            for(i in 0..5) {
                val u=i*.2f
                val a=1.88f*t-1.72f*u+.085f*side
                chain(i+start,start,.067f*side*u*cos(a+.62f),
                    u*(.137f*cos(a)+.04f),(.55f*sin(a)*side+.09f*sin(bank)+.29f*side)*smoothStep(0f,.71f,u))
            }
        }
        for(i in 13..22) {
            val u=(i-13)/9f
            val p=t*2.39f-4.02f*u
            chain(i,13,.52f*u*sin(p),.24f*u*cos(.74f*p)-.29f*u,0f)
        }
    }

    fun hunter(t:Float,roll:Float) {
        for(k in 0..1) {
            val side=k*2f-1
            val start=1+k*7
            val a=10f*t+.14f*sin(t*.81f)
            for(i in 0..6) {
                val u=i/6f
                val l=smoothStep(.31f,.67f,u)
                val stroke=sin(a-1.06f*l-.21f*u)
                chain(start+i,start,-side*l*(.08f+.124f*cos(a)),
                    -.107f*u*cos(a-.53f*l),side*(.52f*stroke+.13f*sqrt(u))-.19f*sin(roll))
            }
        }
    }
}
