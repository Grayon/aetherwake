package io.aetherwake.sky.content

import kotlin.math.*

/**
 * Position-based red silk in the rider's local frame. A fixed step keeps extension,
 * damping and fold resistance independent of the display's frame pacing. Both hems,
 * the central warp and diagonal yarns carry load. Nothing is keyed to a flight clip.
 */
internal class Silk {
    companion object {
        const val ROWS=37
        const val COLS=7
        const val COUNT=ROWS*COLS
        const val STEP=1f/96f
        private const val SPAN=1.195f/(ROWS-1)
        private const val THREAD=.089f/(COLS-1)
    }
    val x=FloatArray(COUNT)
    val y=FloatArray(COUNT)
    val z=FloatArray(COUNT)
    private val px=FloatArray(COUNT)
    private val py=FloatArray(COUNT)
    private val pz=FloatArray(COUNT)
    private val a=IntArray(7*COUNT)
    private val b=IntArray(7*COUNT)
    private val lengths=FloatArray(7*COUNT)
    private val stiffness=FloatArray(7*COUNT)
    private var n=0
    private var t=0f
    private var leftOver=0f
    var generation=0L
        private set
    private var primed=false
    private var lastBank=0f
    private var lastPitch=0f
    private var angularX=0f
    private var angularY=0f

    init {
        fun yarn(i:Int,j:Int,length:Float,tight:Float) {
            if(i<COLS)return
            a[n]=i; b[n]=j; lengths[n]=length
            // A thread anchored to the knot moves only one end. All others split equally.
            stiffness[n++]=if(j<COLS)tight else .5f*tight
        }
        for(r in 0 until ROWS) for(c in 0 until COLS) {
            val i=r*COLS+c
            val width=THREAD*(.72f+.28f*smoothStep(0f,4f,r.toFloat()))
            if(c>0) yarn(i,i-1,width,.95f)
            if(c>1) yarn(i,i-2,width*2f,.45f)
            if(c==COLS-1) yarn(i,i-COLS+1,width*(COLS-1),.28f)
            if(r>0) {
                yarn(i,i-COLS,SPAN,.99f)
                if(c>0) yarn(i,i-COLS-1,hypot(SPAN,width),.6f)
                if(c<COLS-1) yarn(i,i-COLS+1,hypot(SPAN,width),.6f)
            }
            if(r>1) yarn(i,i-COLS*2,2f*SPAN,.38f)
            if(r>4) yarn(i,i-COLS*5,4.92f*SPAN,.098f)
        }
    }

    fun release() {
        primed=false
        generation++
    }

    private fun reset(perch:Float) {
        t=0f
        for(i in 0 until COUNT) {
            val r=i/COLS
            val s=r*SPAN
            val v=(i%COLS-COLS/2)*THREAD*(.72f+.28f*smoothStep(0f,4f,r.toFloat()))
            val wind=-.615f+.736f*perch
            x[i]=wind*s+v*(.36f-.49f*perch)
            y[i]=.138f*s+.034f*sin(8f*s)+v*.95f
            z[i]=(sqrt(1f-wind*wind)-.027f)*s
        }
        x.copyInto(px); y.copyInto(py); z.copyInto(pz)
        primed=true
        generation++
        leftOver=0f; angularX=0f; angularY=0f
    }

    fun advance(dt:Float,bank:Float,pitch:Float,perch:Float,dive:Float,phase:Float,beat:Float) {
        if(!primed) { reset(perch); lastBank=bank; lastPitch=pitch }
        if(dt<=0f) return
        val response=1-exp(-dt*10f)
        val bankSpeed=atan2(sin(bank-lastBank),cos(bank-lastBank))/dt
        angularX+=(bankSpeed.coerceIn(-4f,4f)-angularX)*response
        angularY+=(((pitch-lastPitch)/dt).coerceIn(-3f,3f)-angularY)*response
        lastBank=bank; lastPitch=pitch
        leftOver+=min(.125f,dt)
        while(leftOver>=STEP) {
            leftOver-=STEP
            t+=STEP
            integrate(bank,perch,dive,phase,beat)
            generation++
        }
    }

    private fun integrate(bank:Float,perch:Float,dive:Float,phase:Float,beat:Float) {
        val yawWind=sin(t*1.82f)+.48f*sin(t*.51f)
        val side=-22.6f+perch*27.7f+4.6f*yawWind-6.6f*sin(bank)-4.5f*angularX
        val lift=13.9f+perch*1.5f+3.9f*sin(2.8f*t)+3f*angularY
        val drag=30.4f+5f*perch+22*dive
        for(c in 0 until COLS) {
            val v=(c-COLS/2)*THREAD*.72f
            x[c]=v*(.36f-.49f*perch); y[c]=v*.95f; z[c]=0f
        }
        for(r in 1 until ROWS) {
            val u=r.toFloat()/(ROWS-1)
            val wake=sin(8.5f*t-12.6f*u+1.1f*sin(3.2f*t-5*u))
            val eddy=cos(11f*t-12.6f*u)
            val wakeLift=cos(phase-4.2f*u)*beat
            val flutter=(.46f+.54f*u)*(1f-.42f*dive)
            val ripple=sin(14.1f*t-18.6f*u+1.8f*wakeLift)*(.42f+u)
            val dx=side+flutter*(16.5f*eddy+4f*wakeLift-7f*ripple)
            val dy=lift-9.81f+flutter*(24f*wake+6.3f*wakeLift+18.7f*ripple)+4.1f*(1-smoothStep(.04f,.37f,u))
            val torque=1.8f*eddy+.69f*wakeLift+1.1f*sin(t*6.3f-12f*u)
            for(c in 0 until COLS) {
                val i=r*COLS+c
                val twist=(c-COLS/2)*flutter*torque
                val ox=x[i];val oy=y[i];val oz=z[i]
                x[i]+=(ox-px[i])*.956f+(dx+twist*(1-3.4f*perch))*STEP*STEP
                y[i]+=(oy-py[i])*.956f+(dy-.55f*twist)*STEP*STEP
                z[i]+=(oz-pz[i])*.954f+(drag+twist*(1+.83f*perch))*STEP*STEP
                px[i]=ox;py[i]=oy;pz[i]=oz
            }
        }
        val stream=(.32f+.29f*perch+.13f*dive)*SPAN
        for(k in 0..4) {
            val step=if(k%2==0) 1 else -1
            var edge=if(step==1) 0 else n-1
            val end=if(step==1) n else -1
            while(edge!=end) {
                val i=a[edge];val j=b[edge]
                val dx=x[j]-x[i];val dy=y[j]-y[i];val dz=z[j]-z[i]
                val d=sqrt(dx*dx+dy*dy+dz*dz)
                val scale=stiffness[edge]*(1-lengths[edge]/max(d,.0001f))
                x[i]+=scale*dx; y[i]+=scale*dy; z[i]+=scale*dz
                if(j>=COLS) { x[j]-=scale*dx; y[j]-=scale*dy; z[j]-=scale*dz }
                edge+=step
            }
            // Keep a fold from clipping through the rider, saddle or the base of the tail.
            for(i in COLS until COUNT) {
                val arc=SPAN*(i/COLS)
                val ground= -.026f-.32f*abs(x[i])-.085f*max(0f,z[i]-.25f) + perch*.071f*arc
                if(y[i]<ground) y[i]=ground
                // The slipstream keeps neighbouring folds in sequence. A bank
                // can sweep the tail sideways without bunching it on the nape.
                val forward=z[i-COLS]+stream
                if(z[i]<forward) z[i]+=(forward-z[i])*.67f
                // Inextensible warp tether. Stops a long gust stretching the trailing hem.
                val distance=sqrt(x[i]*x[i]+y[i]*y[i]+z[i]*z[i])
                val free=arc*1.036f+.022f
                if(distance>free) {
                    val r=free/distance
                    x[i]*=r; y[i]*=r; z[i]*=r
                }
            }
        }
        // Resolve the last few percent of extension down each warp from the fixed knot.
        // This cap is unilateral, so the silk can still buckle under compression.
        val limit=SPAN*1.024f
        for(c in 0 until COLS) {
            var sx=0f;var sy=0f;var sz=0f
            for(r in 1 until ROWS) {
                val i=r*COLS+c
                val j=i-COLS
                val dx=x[i]+sx-x[j];val dy=y[i]+sy-y[j];val dz=z[i]+sz-z[j]
                val dd=dx*dx+dy*dy+dz*dz
                if(dd>limit*limit) {
                    val f=limit/sqrt(dd)-1f
                    sx+=dx*f;sy+=dy*f;sz+=dz*f
                }
                x[i]+=sx;y[i]+=sy;z[i]+=sz
                // Correct both Verlet positions so the final projection cannot add energy.
                px[i]+=sx*.85f;py[i]+=sy*.85f;pz[i]+=sz*.85f
            }
        }
    }
}
