package io.aetherwake.sky.content

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class FlightOwnershipTest {
    @Test fun failedConstructionUnwindsOnlyAcquiredOwnersInReverseOrder() {
        val order=listOf("world","log","decoder","sink")
        for(count in 0..order.size) {
            val closed=mutableListOf<String>()
            val failure=IllegalStateException("acquisition $count")
            val thrown=assertThrows(IllegalStateException::class.java) {
                FlightResources.acquire { resources ->
                    for(name in order.take(count))resources.own(name) { closed.add(it) }
                    throw failure
                }
            }
            assertSame(failure,thrown)
            assertEquals(order.take(count).reversed(),closed)
        }
    }

    @Test fun allFinalizersRunOnceEvenIfAudioAndWorldBothThrow() {
        val closed=mutableListOf<String>()
        val resources=FlightResources.acquire { owners ->
            for(name in listOf("world","audio"))owners.own(name) {
                closed.add(it)
                error(it)
            }
            owners
        }
        val error=assertThrows(IllegalStateException::class.java) { resources.close() }
        resources.close()
        assertEquals(listOf("audio","world"),closed)
        assertEquals("audio",error.message)
        assertEquals("world",error.suppressed.single().message)
        val later=mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            closeAll({ error("world") },{ later.add("audio") })
        }
        assertEquals(listOf("audio"),later)
    }

    @Test fun rollbackPreservesTheAcquisitionErrorAndCancellationTakesPriority() {
        val fault=IllegalArgumentException("binding")
        val cleanup=IllegalStateException("destroy")
        val result=assertThrows(IllegalArgumentException::class.java) {
            withRollback({ throw cleanup }) { throw fault }
        }
        assertSame(fault,result)
        assertSame(cleanup,result.suppressed.single())
        val cancel=CancellationException("disposed")
        var closed=false
        assertSame(cancel,assertThrows(CancellationException::class.java) {
            closeAll({ throw fault },{ throw cancel },{ closed=true })
        })
        assertTrue(closed)
        assertSame(fault,cancel.suppressed.single())
    }

    @Test fun missingLateResourcesRollbackOnceAndReplaceAnUnpausedFlightWithAnExit() {
        val joints=List(23) { "Ray_Keel"+it.toString().padStart(2,'0') }
        assertArrayEquals(IntArray(23){it},rigIndices("ray",joints,23,23))
        for(cause in listOf("pressure.png","clone","Keel22","pose")) {
            var paused=false
            var draws=0
            var rollbacks=0
            val errors=mutableListOf<Exception>()
            val guard=StageGuard({ paused=true }) { errors.add(it) }
            guard.protect { draws++ }
            assertFalse(paused)
            repeat(3) {
                guard.protect {
                    draws++
                    withRollback({ rollbacks++ }) {
                        when(cause) {
                            "Keel22" -> rigIndices("ray",joints.dropLast(1),23,23)
                            "pose" -> rigIndices("ray",joints,22,23)
                            else -> error(cause)
                        }
                    }
                }
            }
            assertEquals(cause,2,draws)
            assertEquals(1,rollbacks)
            assertTrue(guard.failed)
            assertTrue(paused)
            assertEquals(1,errors.size)
            assertTrue(errors.single().message!!.contains(if(cause=="pose")"Keel22" else cause))
        }
    }

    @Test fun failedAttachmentNeverBecomesReadyAndStopFailureCannotHideTheExit() {
        var ready=false
        var failure:Exception?=null
        val guard=StageGuard({ error("provider stop") }) { failure=it }
        guard.protect { error("attachment") }
        guard.protect { ready=true }
        assertFalse(ready)
        assertEquals("attachment",failure?.message)
        assertEquals("provider stop",failure?.suppressed?.single()?.message)
    }

    @Test fun cancelledLoadRollsBackAndBypassesRecovery() {
        val guard=StageGuard({ fail("do not suspend") }, { fail("do not show error") })
        val cancellation=CancellationException("leaving Stage")
        var destroyed=false
        val result=assertThrows(CancellationException::class.java) {
            guard.protect {
                withRollback({ destroyed=true }) { throw cancellation }
            }
        }
        assertSame(cancellation,result)
        assertTrue(destroyed)
        assertFalse(guard.failed)
    }
}
