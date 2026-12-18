package io.aetherwake.sky.content

/** Keep immutable entries, never mutate a transform the skeleton may still read.
 * Joint zero and any extra bind entries belong to the model. A rejected list
 * may already contain replacements, so force a complete rebuild on retry. */
internal class JointPoseCache<T>(private val bind: List<T>, private val indices: IntArray) {
    private val pose = bind.toMutableList()
    private val bits = IntArray(10 * indices.size)
    private val changed = IntArray(indices.size)
    var valid = false
        private set

    fun reset() {
        valid = false
        for (i in 1 until indices.size) pose[indices[i]] = bind[indices[i]]
    }

    private fun matches(at: Int, j: Joint) = with(j) {
        bits[at] == x.toRawBits() && bits[at+1] == y.toRawBits() && bits[at+2] == z.toRawBits() &&
            bits[at+3] == qx.toRawBits() && bits[at+4] == qy.toRawBits() &&
            bits[at+5] == qz.toRawBits() && bits[at+6] == qw.toRawBits() &&
            bits[at+7] == sx.toRawBits() && bits[at+8] == sy.toRawBits() && bits[at+9] == sz.toRawBits()
    }

    private fun remember(at: Int, j: Joint) = with(j) {
        bits[at] = x.toRawBits()
        bits[at+1] = y.toRawBits()
        bits[at+2] = z.toRawBits()
        bits[at+3] = qx.toRawBits()
        bits[at+4] = qy.toRawBits()
        bits[at+5] = qz.toRawBits()
        bits[at+6] = qw.toRawBits()
        bits[at+7] = sx.toRawBits()
        bits[at+8] = sy.toRawBits()
        bits[at+9] = sz.toRawBits()
    }

    inline fun submit(joints: Array<Joint>, create: (Joint) -> T, setter: (MutableList<T>) -> Boolean): Boolean {
        val reuse = valid
        valid = false
        var n = 0
        for (i in 1 until indices.size) {
            val joint = joints[i]
            if (reuse && matches(i * 10, joint)) continue
            pose[indices[i]] = create(joint)
            changed[n++] = i
        }
        // Keep submitting the complete pose at the rig's original cadence.
        if (!setter(pose)) return false
        for (k in 0 until n) {
            val i = changed[k]
            remember(i * 10, joints[i])
        }
        valid = true
        return true
    }
}
