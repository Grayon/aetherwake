package io.aetherwake.sky.content

import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameObject
import io.aetherwake.sky.GamePhase
import kotlin.math.*

/** Small control-rate envelopes. All times are seconds on the flight clock. */
internal class FlightMix {
    var dip=0f
        private set
    var wind=0f
        private set
    var rain=0f
        private set
    var bubbles=0f
        private set
    var motorLeft=0f
        private set
    var motorRight=0f
        private set
    var motorRate=1f
        private set

    var motorX=0f
        private set
    var motorY=0f
        private set
    var motorZ=-1f
        private set
    private var hitTime=-1f
    private var crackTime=-1f
    private var depth=0f
    private var hold=0f
    private var callHold=0f
    private var source=-1
    private var closest=0f
    private var approach=0f
    private var bearing=0f
    private var torpedo=false

    fun reset() {
        dip=0f;depth=0f;hold=0f;callHold=0f;wind=0f;rain=0f;bubbles=0f
        hitTime=-1f;crackTime=-1f
        motorLeft=0f;motorRight=0f;motorRate=1f
        beginPass()
    }

    // Each bolt still resolves its own damage. Combine only the near-simultaneous
    // armour responses and secondary explosions that would mask one another.
    fun hit(t:Float):Boolean {
        if(t-hitTime<.055f)return false
        hitTime=t
        return true
    }
    fun crack(t:Float):Boolean {
        if(t-crackTime<.075f)return false
        crackTime=t
        return true
    }
    fun accent(amount:Float) {
        depth=max(amount,depth)
        hold=max(hold,if(amount>.27f).18f else .10f)
    }
    // The long voice never prolongs the much deeper cut from a hull impact.
    fun whaleCall() { callHold=2.18f }

    fun pier(time:Float,phase:GamePhase):Float = when(phase) {
        GamePhase.TITLE -> .215f
        GamePhase.DAWN -> .29f*((26.5f-time)/3f).coerceIn(0f,1f)
        else -> 0f
    }
    fun beginPass() {
        source=-1;closest=Float.POSITIVE_INFINITY
        approach=0f;bearing=0f;torpedo=false
    }

    /** A single foreground motor follows the missile with least time to
     * impact. A distant escort torpedo cannot mask an immediate personal threat. */
    fun observe(o:GameObject) {
        if(o.kind!=GameKind.MISSILE || o.expired || o.age<.01f || o.hp<=0)return
        val duration=if(o.escortThreat)4.4f else 2.9f
        val remaining=duration-o.age
        if(remaining<=0f || remaining>closest || remaining==closest && o.id>=source)return
        closest=remaining;source=o.id
        motorX=o.x;motorY=o.y;motorZ=o.z
        approach=o.age/duration
        bearing=o.nx.coerceIn(-1f,1f)*.78f
        torpedo=o.escortThreat
    }

    private fun smooth(current:Float,target:Float,dt:Float,seconds:Float):Float {
        val v=target+(current-target)*exp(-dt/seconds)
        return if(abs(target-v)<.00035f)target else v
    }

    fun step(elapsed:Float,speed:Float,dive:Float,storm:Float,sea:Float,menu:Boolean) {
        // A delayed render frame must not turn an entire ramp into one step.
        val dt=elapsed.coerceIn(0f,.040f)
        val target=max(if(hold>0f)depth else 0f,if(callHold>0f).17f else 0f)
        dip=smooth(dip,target,dt,if(target>dip).054f else .169f).coerceIn(dip-.060f,dip+.075f)
        callHold=max(0f,callHold-dt)
        hold=max(0f,hold-dt)
        if(hold==0f)depth=0f
        val moving=if(menu)0f else (speed/7f).coerceIn(0f,1f)
        val air=moving*(.048f+(speed*.0061f).coerceIn(0f,.136f)+.100f*dive.coerceIn(0f,1f))
        wind=smooth(wind,air*(1-.91f*sea),dt,.179f)
        rain=smooth(rain,if(menu)0f else .349f*storm.coerceIn(0f,1f),dt,.236f)
        bubbles=smooth(bubbles,if(menu)0f else .218f*sea,dt,.165f)
        val active=!menu && source>=0
        // The whine moves up through the wind bed. The bubble trail of an
        // escort torpedo sits below the pitch of a rocket in open air.
        val near=approach*approach
        val level=if(active)(.113f+.267f*near)*(if(torpedo).84f else 1f) else 0f
        val rate=if(active)(.83f+.49f*near)*(if(torpedo).79f else 1f) else 1f
        val decay=if(active).068f else .025f
        motorLeft=smooth(motorLeft,level*sqrt(1-bearing),dt,decay)
        motorRight=smooth(motorRight,level*sqrt(1+bearing),dt,decay)
        motorRate=smooth(motorRate,rate,dt,.093f)
    }
}
