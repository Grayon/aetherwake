package io.aetherwake.sky.content

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** SDK-independent motion checks. The variables refer to measured geometry in the saddle frame. */
class FlightMotionTest {
    @Test fun theMountLiftsItsHeadAtTheFirstSpoutOnlyDuringTheHarbourPass() {
        for (hz in listOf(24,72,90)) {
            val m=FlightMotion()
            var left=0f
            var down=0f
            var up=0f
            var last=0f
            for (frame in 0..26*hz) {
                val t=frame.toFloat()/hz
                m.rider.watch(t,0f,0f,0f,0f,0f,false)
                m.advance(1f/hz,0f,0f,0f,1f,0f,0f)
                val yaw=m.rider.neckYaw
                val pitch=m.rider.neckPitch
                if (t<=14f || t>=24f) {
                    assertEquals(0f,yaw,0f)
                    assertEquals(0f,pitch,0f)
                }
                assertTrue(abs(yaw-last)*hz<.44f)
                last=yaw
                if (t in 16f..18f) left=min(left,yaw)
                if (t in 15f..16f) down=min(down,pitch)
                if (t in 18f..20f) up=max(up,pitch)
            }
            assertTrue(left < -.35f && down < -.07f && up>.17f)
        }
    }

    @Test fun perchGlideRollAndDiveKeepAnchorsAndTension() {
        for(hz in listOf(24,72,90)) {
            val m=FlightMotion()
            val fabric=Silk()
            var stroke=0
            var minY=1f
            var maxY=-1f
            var maxStretch=0f
            var maxSingleEdge=0f
            var maxVelocity=0f
            var maxWidth=0f
            var minWidth=1f
            var maxBend=0f
            var lastX=0f
            var lastY=0f
            var lastZ=0f
            val dt=1f/hz
            repeat(26*hz) { frame ->
                val t=frame*dt
                val banking=if(t<10) 0f else sin(2.6f*t)*.74f
                val roll=banking+smoothStep(13f,16f,t)*6.2831853f
                val dock=smoothStep(3f,2f,t)
                val dive=smoothStep(12f,13f,t)*smoothStep(18f,16f,t)
                val energy=if(t in 5f..10f) 1f else .61f*(1-dock)*(1-dive)
                m.advance(dt,if(t<2)0f else 13f+15*dive,energy,dive,dock,roll,-dive*.82f)
                fabric.advance(dt,m.bank,m.lean,m.perch,m.dive,m.phase,m.beat)
                if(m.impulse)stroke++
                assertEquals(0f,fabric.x[Silk.COLS/2],0f)
                assertEquals(0f,fabric.y[Silk.COLS/2],0f)
                assertEquals(0f,fabric.z[Silk.COLS/2],0f)
                val tip=Silk.COUNT-1-Silk.COLS/2
                val velocity=hypot(fabric.x[tip]-lastX,hypot(fabric.y[tip]-lastY,fabric.z[tip]-lastZ))*hz
                if(t>1f)maxVelocity=max(maxVelocity,velocity)
                lastX=fabric.x[tip];lastY=fabric.y[tip];lastZ=fabric.z[tip]
                for(i in Silk.COLS until Silk.COUNT step Silk.COLS) {
                    val j=i+Silk.COLS-1
                    val width=hypot(fabric.x[i]-fabric.x[j],hypot(fabric.y[i]-fabric.y[j],fabric.z[i]-fabric.z[j]))
                    if(t>1f){minWidth=min(minWidth,width);maxWidth=max(maxWidth,width)}
                    val a=i+Silk.COLS/2
                    maxBend=max(maxBend,abs(fabric.y[i]+fabric.y[j]-2*fabric.y[a]))
                }
                if(t in 5f..10f) {
                    minY=min(minY,fabric.y[tip])
                    maxY=max(maxY,fabric.y[tip])
                }
                for(c in 0 until Silk.COLS) {
                    var arc=0f
                    for(i in c+Silk.COLS until Silk.COUNT step Silk.COLS) {
                        val j=i-Silk.COLS
                        val length=hypot(fabric.x[i]-fabric.x[j],hypot(fabric.y[i]-fabric.y[j],fabric.z[i]-fabric.z[j]))
                        assertTrue(length.isFinite())
                        maxSingleEdge=max(maxSingleEdge,length)
                        assertTrue(fabric.z[i]>0f)
                        arc+=length
                    }
                    maxStretch=max(maxStretch,arc)
                }
            }
            println("Silk hz=$hz maxArc=$maxStretch maxEdge=$maxSingleEdge range=${maxY-minY} strokes=$stroke speed=$maxVelocity width=$minWidth..$maxWidth bend=$maxBend")
            assertTrue("scarf stretched $maxStretch",maxStretch<1.225f)
            assertTrue("single edge $maxSingleEdge",maxSingleEdge<1.226f/(Silk.ROWS-1))
            assertTrue("hem flutter",maxY-minY>.15f)
            assertTrue("tip speed $maxVelocity",maxVelocity<10f)
            assertTrue("powered strokes",stroke in 5..18)
        }
    }

    @Test fun pauseFreezesEveryNodeAndRestartsWithoutASnap() {
        val fabric=Silk()
        val m=FlightMotion()
        repeat(71) {
            m.advance(1/72f,15f,.72f,.1f,0f,-.6f,.09f)
            fabric.advance(1/72f,m.bank,m.lean,m.perch,m.dive,m.phase,m.beat)
        }
        val points=listOf(fabric.x,fabric.y,fabric.z)
        val frozen=points.map{it.copyOf()}
        val phase=m.phase
        repeat(144) {
            m.advance(0f,19f,1f,.6f,0f,.81f,.8f)
            fabric.advance(0f,0f,0f,0f,0f,m.phase,m.beat)
        }
        assertEquals(phase,m.phase,0f)
        assertFalse(m.impulse)
        points.forEachIndexed{i,v->assertArrayEquals(frozen[i],v,0f)}
        fabric.advance(.016f,m.bank,m.lean,m.perch,m.dive,m.phase,m.beat)
        points.forEachIndexed {i,v->
            val step=v.indices.maxOf{abs(v[it]-frozen[i][it])}
            assertTrue("cloth coordinate $i jumped $step",step<.09f)
        }
    }

    @Test fun cleanGlideReleasesFlapAndRollWithoutPhaseReset() {
        val m=FlightMotion()
        var last=0f
        repeat(1440){ i->
            m.advance(1/90f,12f,if(i<360).87f else 0f,0f,0f,if(i<540).5f else 0f,0f)
            val delta=atan2(sin(m.phase-last),cos(m.phase-last))
            assertTrue("phase step $i $delta",delta in .001f.. .11f)
            last=m.phase
        }
        assertTrue(m.beat<.01f)
        assertTrue(abs(m.bankRate)<.01f)
    }

    private fun nearLength(j:Joint,k:Joint,n:String) {
        val bind=hypot(j.bx-k.bx,hypot(j.by-k.by,j.bz-k.bz))
        val current=hypot(j.x-k.x,hypot(j.y-k.y,j.z-k.z))
        assertEquals("bone $n",bind,current,1.2e-5f)
    }

    private fun span(side:Float):FlightPose {
        val u=floatArrayOf(0f,.069f,.130f,.14f,.153f,.217f,.278f,.29f,.326f,.43f,.528f,.676f,.823f,.941f)
        return FlightPose(Array(29){i->
            if(i==0)Joint(0f,0f,0f)
            else {
                val d=u[(i-1)%14]
                Joint(side*d,.082f*sin(4.3f*d),.113f*d*d-.077f*sin(4.7f*d))
            }
        })
    }

    @Test fun theNearAndFarWingsTransmitDifferentLightDuringATurn() {
        val light=WingIrradiance()
        val flat=FlightPose(Array(29) { i -> Joint((if(i==0)0 else (i-1)%14)*.07f,0f,0f) })
        light.observer.set(0f,-1.6f,2f)
        light.source.set(0f,.8f,-.6f)
        val transmitted=light.transmitted(flat,1f)
        assertTrue(transmitted>.8f)
        light.observer.set(0f,1.6f,2f)
        assertTrue(light.transmitted(flat,1f)<.3f*transmitted)
        light.source.set(1f,0f,0f)
        assertEquals(0f,light.transmitted(flat,1f),.00001f)
        val left=span(-1f)
        val right=span(1f)
        val m=FlightMotion()
        light.source.set(.6f,.48f,-.64f)
        light.observer.set(.2f,.55f,2.6f)
        var peakDifference=0f
        var smallest=1f
        var largest=0f
        repeat(7*90) { i ->
            m.advance(1f/90f,16f,.88f,.03f,0f,.61f*sin(i*.031f),.03f)
            left.wing(m,-1f)
            right.wing(m,1f)
            val a=light.transmitted(left,-1f)
            val b=light.transmitted(right,1f)
            assertTrue(a in 0f..1f && b in 0f..1f)
            peakDifference=max(peakDifference,abs(a-b))
            smallest=min(smallest,a)
            largest=max(largest,a)
        }
        assertTrue("left/right differential $peakDifference",peakDifference>.13f)
        assertTrue("range $smallest..$largest",largest-smallest>.16f)
    }

    @Test fun fingersUnfurlBeforeTheFirstStrokeAndKeepTheirLengths() {
        val m=FlightMotion()
        val rigs=listOf(span(-1f),span(1f))
        var maxY=-1f
        var minY=1f
        var lag=0f
        var tipMotion=0f
        repeat(72*14) { frame ->
            val t=frame/72f
            val perch=smoothStep(3.2f,1.1f,t)
            val dive=smoothStep(9f,10f,t)*smoothStep(12f,11f,t)
            m.advance(1/72f,14f+17f*dive,.91f*(1f-perch),dive,perch,
                .61f*sin(2.2f*t)*smoothStep(7f,9f,t),-.7f*dive)
            for((index,p) in rigs.withIndex()) {
                val j=p.joints
                val prev=j[14].y
                p.wing(m,index*2f-1f)
                if(t<.9f)for(v in j) {
                    assertEquals(v.bx,v.x,1e-6f)
                    assertEquals(v.by,v.y,1e-6f)
                    assertEquals(v.bz,v.z,1e-6f)
                    assertEquals(1f,v.qw,1e-6f)
                }
                for(i in 2..14)nearLength(j[i],j[i-1],"span $i")
                for(v in j) {
                    assertEquals(1f,v.qx*v.qx+v.qy*v.qy+v.qz*v.qz+v.qw*v.qw,1e-5f)
                    assertTrue(v.sz in .90f..1.001f)
                }
                if(t in 3.5f..7f) {
                    maxY=max(maxY,j[14].y)
                    minY=min(minY,j[14].y)
                    lag=max(lag,abs(j[14].qz-j[3].qz))
                }
                if(t>1f)tipMotion=max(tipMotion,abs(j[14].y-prev))
            }
        }
        assertTrue("insufficient lift $minY $maxY",maxY-minY>.8f)
        assertTrue("rigid wrist $lag",lag>.28f)
        assertTrue("wingtip snap $tipMotion",tipMotion<.14f)
    }

    @Test fun silkRenderMeshKeepsItsKnotAndDoesNotDriftAtZeroDt() {
        val surface=SilkSurface()
        assertEquals(SilkSurface.SIZE-1,surface.indices.max().toInt())
        assertTrue(surface.indices.size%3==0)
        val fabric=Silk()
        val motion=FlightMotion()
        var farthest=0f
        repeat(600){ frame->
            val t=frame/60f
            val perch=smoothStep(3f,1f,t)
            motion.advance(1/60f,18f,.65f,0f,perch,.47f*sin(2.2f*t),.24f*sin(.6f*t))
            with(motion){ fabric.advance(1/60f,bank,lean,this.perch,dive,phase,beat) }
            surface.update(fabric,motion.clock,1f)
            with(surface) {
                for(values in listOf(x,y,z))assertEquals(0f,values[SilkSurface.W/2],1e-7f)
                for(i in x.indices) {
                    val dist=hypot(x[i],hypot(y[i],z[i]))
                    farthest=max(farthest,dist)
                    assertTrue(dist.isFinite() && dist<.77f)
                    assertTrue(red[i] in 0f..1f && green[i] in 0f..1f && blue[i] in 0f..1f)
                }
            }
        }
        assertTrue(farthest>.62f)
        val frozen=listOf(surface.x,surface.y,surface.z).map{it.copyOf()}
        fabric.advance(0f,0f,0f,1f,1f,1f,1f)
        surface.update(fabric,motion.clock,1f)
        listOf(surface.x,surface.y,surface.z).forEachIndexed{i,v->assertArrayEquals(frozen[i],v,0f)}
    }

    @Test fun silkGathersInsideTheKnotButUnfurlsAndTwistsInFlight() {
        val silk=Silk()
        val mesh=SilkSurface()
        fun width(row:Int):Float {
            val i=row*SilkSurface.W
            val k=i+SilkSurface.W-1
            return with(mesh){hypot(x[k]-x[i],hypot(y[k]-y[i],z[k]-z[i]))}
        }
        var minTwist=1f
        var maxTwist=-1f
        repeat(720) { tick ->
            val t=tick/72f
            silk.advance(1f/72f,.57f*sin(1.4f*t),.43f*cos(t),smoothStep(2f,.2f,t),
                .65f+.21f*cos(t),6.3f*t,.56f)
            mesh.update(silk,t,1f)
            val tied=width(0)
            assertTrue("loose cloth at nape $t $tied",tied in .008f.. .012f)
            assertTrue("hem narrowed at $t",width(8)>tied*1.65f)
            val i=SilkSurface.W*(SilkSurface.H/2)
            val edge=(mesh.x[i+SilkSurface.W-1]-mesh.x[i])/width(SilkSurface.H/2)
            minTwist=min(minTwist,edge)
            maxTwist=max(maxTwist,edge)
        }
        assertTrue("flat scarf $minTwist .. $maxTwist",maxTwist-minTwist>.45f)
    }

    // Same landmarks as the compacted R9 GLB in tools/animation/skin.py.
    private fun passenger()=FlightPose(Array(RiderMotion.JOINTS){i->
        val s=if(i<36)-1f else 1f
        when(i) {
            26 -> Joint(0f,.040f,.067f)
            27 -> Joint(0f,.110f,.049f)
            28 -> Joint(0f,.067f,.056f)
            29 -> Joint(0f,.114f,.026f)
            30,36 -> Joint(s*.019f,.093f,.036f)
            31,37 -> Joint(s*.032f,.0675f,.031f)
            32,34,38,40 -> Joint(s*.0305f,.0595f,-.002f)
            33,39 -> Joint(s*.033f,.0575f,-.013f)
            35,41 -> Joint(s*.014f,.055f,.077f)
            else -> Joint(.01f*(i%2),-.008f*i,.04f*i)
        }
    })

    @Test fun pilotLooksFirstShiftsWeightThenBracesAndOffersOneHand() {
        for(hz in listOf(24,72,90)){
            val m=FlightMotion()
            val p=passenger()
            val j=p.joints
            val dt=1f/hz
            var maxGap=0f
            var maxRise=0f
            var maxBend=0f
            var maxTurn=0f
            var maxStep=0f
            var minStep=1f
            var handSpan=0f
            var napeZ=0f
            var elbowFlex=0f
            var leftDistance=0f
            var rightDistance=0f
            repeat(16*hz){n->
                val t=n*dt
                val dock=smoothStep(2.3f,1.12f,t)
                val turn=smoothStep(2.5f,2.83f,t)*smoothStep(5.16f,4.86f,t)
                val dive=smoothStep(5f,6f,t)*smoothStep(8f,7f,t)
                val eye=smoothStep(8f,10f,t)*smoothStep(14f,12f,t)
                val oldX=j[29].x
                val oldY=j[29].y
                m.rider.watch(257f+t,-.63f*turn,.13f,.8f*turn,0f,eye,turn>.2f)
                m.advance(dt,19f,.94f*(1-dock),dive,dock,.51f*turn,-.7f*dive,turn)
                p.dragon(m)
                for(i in listOf(30,36)){
                    nearLength(j[i],j[i+1],"upper arm")
                    nearLength(j[i+1],j[i+2],"forearm")
                    nearLength(j[i+2],j[i+3],"fingers")
                }
                for(v in j)assertEquals(1f,v.qx*v.qx+v.qy*v.qy+v.qz*v.qz+v.qw*v.qw,2e-5f)
                if(t<7.9f)maxGap=max(maxGap,abs(j[34].z-j[32].z)+abs(j[34].y-j[32].y))
                assertEquals(j[38].y,j[40].y,1e-7f)
                maxRise=max(maxRise,j[26].y)
                maxBend=max(maxBend,-j[28].qx)
                maxTurn=max(maxTurn,j[29].qy)
                maxStep=max(maxStep,hypot(j[29].x-oldX,j[29].y-oldY)*hz)
                if(t in 3.1f..4.3f)minStep=min(minStep,j[29].x)
                handSpan=max(handSpan,j[34].x-j[32].x)
                napeZ=max(napeZ,abs(j[27].z-j[27].bz))
                elbowFlex=max(elbowFlex,abs(j[31].qx-j[30].qx))
                if(t in 3.1f..4.2f) {
                    val l=span(-1f);val r=span(1f)
                    l.wing(m,-1f);r.wing(m,1f)
                    leftDistance+=l.joints[14].z
                    rightDistance+=r.joints[14].z
                }
                if(t>15.6f)assertEquals(j[32].z,j[34].z,1e-6f)
                if(t in 2.7f..2.77f)assertTrue(j[29].qy>j[28].qy&&m.lead>m.turn&&m.turn>m.rudder)
            }
            println("Pilot hz=$hz handSpan=$handSpan nape=$napeZ shift=$minStep rise=$maxRise turn=$maxTurn bend=$maxBend elbow=$elbowFlex speed=$maxStep")
            assertTrue(maxGap<1e-6f&&maxRise>.044f&&maxBend>.11f&&maxTurn>.27f)
            assertTrue(minStep<-.009f&&napeZ>.012f&&elbowFlex>.17f)
            assertTrue(handSpan>.032f&&maxStep<.36f)
            assertTrue(leftDistance-rightDistance>.094f*hz)
        }
    }

    @Test fun releaseUncurlsTheGloveAndEyelidsCloseIndependently() {
        val m=FlightMotion()
        var closures=0
        var previous=0f
        repeat(72*20) { n->
            val t=n/72f
            val look=smoothStep(3f,5f,t)*smoothStep(13f,12f,t)
            m.rider.watch(259f+t,0f,0f,0f,0f,look,false)
            m.advance(1f/72f,14f,.57f,0f,0f,0f,0f)
            val eyelid=m.rider.blink
            assertTrue(eyelid in 0f..1f)
            if(previous<=.9f&&eyelid>.9f)closures++
            val hand=m.rider.openHand
            assertTrue(hand in 0f..1f)
            if(t<3f||t>14f)assertEquals(0f,hand,1e-6f)
            if(t in 8.3f..11.8f)assertEquals(1f,hand,1e-6f)
            m.advance(0f,0f,0f,0f,1f,1f,1f)
            assertEquals(eyelid,m.rider.blink,0f)
            assertEquals(hand,m.rider.openHand,0f)
            previous=eyelid
        }
        assertEquals(6,closures)
    }

    @Test fun crosswindCannotUnseatRiderOrSeparateNeckFromKnot() {
        val motion=FlightMotion()
        val p=passenger()
        repeat(900){ n->
            val t=n/75f
            motion.advance(.01333333f,22f,.85f,.5f+.5f*cos(t),smoothStep(2f,1f,t),
                6.283185f*smoothStep(6f,10f,t),.78f*sin(t))
            p.dragon(motion)
            for(i in 2..12)nearLength(p.joints[i],p.joints[i-1],"tail $i")
            for(i in 14..17)nearLength(p.joints[i],p.joints[i-1],"neck $i")
            nearLength(p.joints[28],p.joints[26],"lumbar")
            nearLength(p.joints[27],p.joints[28],"collar")
            nearLength(p.joints[29],p.joints[27],"neck")
            assertTrue(abs(p.joints[26].x)<.009f && abs(p.joints[26].y-.04f)<.009f)
            for(j in p.joints)assertTrue(j.x.isFinite()&&j.y.isFinite()&&j.z.isFinite())
        }
    }

    @Test fun aimGlanceStaysSubtleAndNeverShiftsRiderWeightOrPerchPose() {
        val m=FlightMotion()
        val base=FlightMotion()
        val p=passenger()
        val q=passenger()
        repeat(180) {
            m.rider.watch(60f,1f,-.8f,.5f,0f,0f,true)
            base.rider.watch(60f,0f,0f,0f,0f,0f,false)
            m.advance(1f/60f,15f,.6f,0f,0f,0f,0f,0f)
            base.advance(1f/60f,15f,.6f,0f,0f,0f,0f,0f)
            p.dragon(m)
            q.dragon(base)
            // Rider hip lateral weight shift is decoupled from aim jumps.
            assertEquals(q.joints[26].x,p.joints[26].x,1e-5f)
            // Subtle dragon head-tip glance stays tightly bounded (<= ~4.3 deg).
            assertTrue(abs(m.rider.dragonGlanceYaw)<=.076f)
            assertTrue(abs(m.rider.dragonGlancePitch)<=.051f)
        }
        assertTrue(m.rider.dragonGlanceYaw<-.05f)
        assertTrue(m.rider.dragonGlancePitch<-.03f)
        // On the dock (perch=1), dragon head-tip aim glance relaxes to zero.
        repeat(240) {
            m.rider.watch(5f,1f,1f,0f,0f,0f,false)
            m.advance(1f/60f,0f,0f,0f,1f,0f,0f,0f)
        }
        assertTrue(abs(m.rider.dragonGlanceYaw)<.001f)
        assertTrue(abs(m.rider.dragonGlancePitch)<.001f)
    }
}
