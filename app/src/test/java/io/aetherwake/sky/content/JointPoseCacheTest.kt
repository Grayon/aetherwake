package io.aetherwake.sky.content

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class JointPoseCacheTest {
    private val bind = List(4) { Any() }
    private val cache = JointPoseCache(bind, intArrayOf(2, 3, 0))
    private val joints = Array(3) { Joint(0f, 0f, 0f) }
    private var created = 0
    private var sends = 0
    private lateinit var pose: List<Any>

    private fun send(accepted: Boolean = true): Boolean =
        cache.submit(joints, { created++; Any() }) {
            sends++
            pose = it.toList()
            accepted
        }

    @Test fun onlyChangedImmutableEntriesAreReplacedAndRootAndExtrasStayBound() {
        assertTrue(send())
        val initial = pose
        repeat(4) { assertTrue(send()) }
        assertEquals(5, sends)
        assertEquals(2, created)
        for (i in bind.indices) assertSame(initial[i], pose[i])
        assertSame(bind[2], pose[2])
        assertSame(bind[1], pose[1])
        joints[1].x = -0.0f
        send()
        assertNotSame(initial[3], pose[3])
        assertSame(initial[0], pose[0])
        assertEquals(3, created)
        cache.reset()
        assertFalse(cache.valid)
        send()
        assertNotSame(initial[0], pose[0])
        assertEquals(5, created)
    }

    @Test fun oneBitInAnyOfTenFieldsIncludingANanPayloadIsSignificant() {
        val fields = listOf(Joint::x, Joint::y, Joint::z, Joint::qx, Joint::qy,
            Joint::qz, Joint::qw, Joint::sx, Joint::sy, Joint::sz)
        val j = joints[2]
        send()
        for (field in fields) {
            val before = pose[0]
            val old = field.get(j)
            field.set(j, Float.fromBits(old.toRawBits() xor 1))
            send()
            assertNotSame(field.name, before, pose[0])
            val after = pose[0]
            send()
            assertSame(after, pose[0])
        }
        j.qz = Float.fromBits(0x7fc00001)
        send()
        val nan = pose[0]
        send()
        assertSame(nan, pose[0])
        j.qz = Float.fromBits(0x7fc00002)
        send()
        assertNotSame(nan, pose[0])
    }

    @Test fun rejectionAndThrownSetterRetryEvenWhenTheNextPoseReverts() {
        send()
        joints[1].sx = 2f
        assertFalse(send(false))
        val rejected = pose[3]
        assertFalse(cache.valid)
        assertTrue(send())
        assertNotSame(rejected, pose[3])
        val accepted = pose[3]
        joints[1].sx = 3f
        val failure = CancellationException("closed")
        assertSame(failure, assertThrows(CancellationException::class.java) {
            cache.submit(joints, { Any() }) { throw failure }
        })
        assertFalse(cache.valid)
        joints[1].sx = 2f
        assertTrue(send())
        assertNotSame(accepted, pose[3])
        val retried = pose[3]
        send()
        assertSame(retried, pose[3])
    }
}
