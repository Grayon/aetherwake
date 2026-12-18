package io.aetherwake.sky.content

import kotlin.math.*

/** A moving density field as a cloud bank crosses the flight frame.
 * Distinct left/right views come from the actual vertex depths. Continuous
 * noise follows flight time even across a pause or a direct chapter seek.
 * This reuses the transition draw call and never samples a screen image. */
internal class CloudCrossing {
    enum class Medium { NIGHT, COLD, WARM, WATER, HIT }
    companion object {
        const val COLS=69
        const val ROWS=57
        const val POINTS=COLS*ROWS
        fun rising(t:Float)=window(t,543.52f,546.74f,547.44f,550.89f)
        private const val EDGE=64
        private const val MASK=EDGE-1
    }
    private val noise=FloatArray(EDGE*EDGE)
    val x=FloatArray(POINTS)
    val y=FloatArray(POINTS)
    val z=FloatArray(POINTS)
    val color=IntArray(POINTS)
    private val radius=FloatArray(POINTS)
    init {
        var seed=2005137
        for(i in noise.indices) {
            seed=seed*1664525+1013904223
            noise[i]=(seed ushr 8)/8388608f-1f
        }
        // Concentrate vertices in the visible field. The apron is wide
        // enough for off-axis views without a near rim during the fade.
        fun point(j:Int,n:Int):Float {
            val v=2f*j/(n-1)-1f
            return 2.53f*v+3.79f*v*v*v*v*v
        }
        for(j in 0 until ROWS)for(i in 0 until COLS) {
            val k=j*COLS+i
            val u=point(i,COLS)
            val v=point(j,ROWS)
            x[k]=u
            y[k]=v
            radius[k]=(u*u+v*v)*.17f
        }
    }
    private fun field(u:Float,v:Float):Float {
        val a=floor(u).toInt()
        val b=floor(v).toInt()
        val du=u-a
        val dv=v-b
        val p=du*du*(3-2*du)
        val q=dv*dv*(3-2*dv)
        val l=a and MASK
        val r=(a+1) and MASK
        val t=(b and MASK)*EDGE
        val s=((b+1) and MASK)*EDGE
        val hi=noise[t+l]+(noise[t+r]-noise[t+l])*p
        val lo=noise[s+l]+(noise[s+r]-noise[s+l])*p
        return hi+(lo-hi)*q
    }
    fun update(time:Float,weight:Float,kind:Medium) {
        val drift=.241f*time
        val ascent=if(kind==Medium.WATER)-.81f else .436f
        val t=time*ascent
        val base=weight.coerceIn(0f,1f)
        val partial=base*(1f-base)
        val reach=1.19f-.44f*base
        for(k in x.indices) {
            val r=radius[k]
            // A hit stains peripheral vision, leaving the targeting
            // reticle and the next incoming projectile unobscured.
            if(kind==Medium.HIT) {
                z[k]=-2.78f
                color[k]=DynamicSurface.rgba(.639f,.037f,.008f,
                    base*(.155f+1.24f*smoothStep(.076f,.948f,r)))
                continue
            }
            val u=reach*x[k]
            val v=reach*y[k]
            val a=field(.73f*u+drift,.96f*v-t)
            val b=field(2.32f*u+.47f*a+.78f*drift,2.86f*v+.38f*u-.76f*t)
            val c=field(5.68f*u-.45f*b-.51f*drift,6.43f*v+.72f*a-t)
            val billow=.64f*a+.31f*b+.143f*c
            val angle=smoothStep(.19f,1.61f,r)
            val shaft=smoothStep(1.08f,-.19f,((u+.39f*v)*.57f-.21f).let { it*it }+
                (v-.57f)*(v-.57f)*.242f)+.28f*b+.14f*c
            val light=(.397f+.405f*shaft+.192f*billow-.22f*angle).coerceIn(0f,1f)
            val amount=base+partial*(.79f*billow+.26f*angle-.21f)
            z[k]=-3.02f+.212f*a+.086f*c
            color[k]=when(kind) {
                Medium.NIGHT -> DynamicSurface.rgba(.004f+.006f*light,.01f+.015f*light,.022f+.03f*light,base)
                Medium.WATER -> DynamicSurface.rgba(.007f+.021f*light,.04f+.226f*light,.09f+.236f*light,amount)
                Medium.WARM -> DynamicSurface.rgba(.285f+.714f*light,.212f+.512f*light,.228f+.256f*light,amount)
                else -> DynamicSurface.rgba(.213f+.714f*light,.291f+.668f*light,.402f+.581f*light,amount)
            }
        }
    }
}
