package io.aetherwake.sky.content

import kotlin.math.sqrt

/** Pose in the calibrated flight frame. Rows are the local right, up and
 * backward axes of the listener expressed in world coordinates. */
internal class ListeningPoint {
    private var px=0f
    private var py=0f
    private var pz=0f
    private var xx=1f
    private var xy=0f
    private var xz=0f
    private var yx=0f
    private var yy=1f
    private var yz=0f
    private var zx=0f
    private var zy=0f
    private var zz=1f

    fun move(x:Float,y:Float,z:Float,qx:Float,qy:Float,qz:Float,qw:Float) {
        val length=qx*qx+qy*qy+qz*qz+qw*qw
        if(length<.0001f || !length.isFinite() || !x.isFinite() || !y.isFinite() || !z.isFinite())return
        px=x;py=y;pz=z
        val s=2f/length
        xx=1-s*(qy*qy+qz*qz)
        xy=s*(qx*qy+qw*qz)
        xz=s*(qx*qz-qw*qy)
        yx=s*(qx*qy-qw*qz)
        yy=1-s*(qx*qx+qz*qz)
        yz=s*(qy*qz+qw*qx)
        zx=s*(qx*qz+qw*qy)
        zy=s*(qy*qz-qw*qx)
        zz=1-s*(qx*qx+qy*qy)
    }

    fun direction(x:Float,y:Float,z:Float):Int {
        val a=x-px
        val b=y-py
        val c=z-pz
        if(a*a+b*b+c*c<.0001f)return Hrtf.direction(0f,0f,-1f)
        return Hrtf.direction(xx*a+xy*b+xz*c,yx*a+yy*b+yz*c,zx*a+zy*b+zz*c)
    }

    /** Keep the mix anchored at normal combat range. The huge animal and
     * distant thunder retain presence even at hundreds of metres. */
    fun level(x:Float,y:Float,z:Float):Float {
        val dx=x-px
        val dy=y-py
        val dz=z-pz
        val d=sqrt(dx*dx+dy*dy+dz*dz)
        return .70f+.48f/(1+d/39f)
    }
}
