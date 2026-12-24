package io.aetherwake.sky.content

import kotlin.math.*

internal fun smoothStep(a:Float,b:Float,v:Float):Float {
    val u=((v-a)/(b-a)).coerceIn(0f,1f)
    return u*u*(3f-2f*u)
}

/**
 * Integrated phase, independent of the time since the encounter began. A climb can
 * interrupt a glide without snapping back to an arbitrary part of the wing stroke.
 */
internal class FlightMotion {
    var phase=0f
        private set
    var beat=0f
        private set
    var perch=0f
        private set
    var dive=0f
        private set
    var bank=0f
        private set
    var bankRate=0f
        private set
    var lean=0f
        private set
    var clock=0f
        private set
    var impulse=false
        private set
    val rider=RiderMotion()
    var lead=0f
        private set
    var turn=0f
        private set
    var wake=0f
        private set
    var rudder=0f
        private set
    private var angle=0f
    private var primed=false
    val heave get() = (-.034f*sin(phase-.88f)*beat+.008f*sin(1.9f*clock))*(1f-perch)
    val nod get() = (-.043f*cos(phase-.51f)*beat+.012f*sin(1.5f*clock))*(1f-perch)

    fun advance(dt:Float, speed:Float, power:Float, diveAmount:Float,
                rest:Float, roll:Float, pitch:Float, intent:Float=1.47f*sin(roll)) {
        impulse=false
        if(!primed) { bank=roll; beat=power; perch=rest; dive=diveAmount; primed=true }
        if(dt<=0f) return
        clock+=dt
        // Propagate a turn down the animal with weighty biological lag (~0.55 s head to tail).
        // The signed cue excludes cinematic rolls and is stable across ±π.
        val cue=intent.coerceIn(-1f,1f)*(1f-rest)
        lead+=(cue-lead)*(1f-exp(-dt*5.4f))
        turn+=(lead-turn)*(1f-exp(-dt*3.4f))
        wake+=(turn-wake)*(1f-exp(-dt*2.3f))
        rudder+=(wake-rudder)*(1f-exp(-dt*1.8f))
        val delta=atan2(sin(roll-bank),cos(roll-bank))
        bankRate+=(delta.coerceIn(-.75f,.75f)*3.2f-bankRate)*(1-exp(-dt*4.5f))
        bank+=delta*(1-exp(-dt*4.0f))
        lean+=(pitch.coerceIn(-1f,1f)-lean)*(1-exp(-dt*2.4f))
        dive+=(diveAmount-dive)*(1-exp(-dt*4.2f))
        perch+=(rest-perch)*(1-exp(-dt*7f))
        val gust=.5f+.32f*sin(clock*1.72f)+.18f*sin(clock*.713f)
        // Short flurries of powered strokes interleaved with flat-wing soaring.
        // Hold wings steadier into a deep carve unless actively climbing.
        val coast=smoothStep(.2f,.74f,gust+power*.47f)
        val carveSoar=1f-.32f*smoothStep(.28f,.75f,abs(turn))*(1f-max(lean,0f).coerceIn(0f,1f))
        val effort=(power*.92f+abs(bankRate)*.08f+max(lean,0f)*.35f)
            .coerceIn(0f,1f)*(.22f+.78f*coast)*carveSoar*(1f-.86f*dive)
        beat+=(effort-beat)*(1-exp(-dt*2.8f))
        val f=(.37f+.48f*beat+.006f*speed.coerceIn(0f,20f)+.05f*sin(clock*.58f))
        val last=angle
        angle+=dt*6.2831853f*f*(1f-.74f*perch)
        impulse=last<2.49f && angle>=2.49f && beat>.32f && perch<.28f
        if(angle>=6.2831853f) angle-=6.2831853f
        // Briefer power stroke through the midline, slower recovery.
        phase=angle-.21f*sin(angle)
        rider.advance(dt,this)
    }
}
