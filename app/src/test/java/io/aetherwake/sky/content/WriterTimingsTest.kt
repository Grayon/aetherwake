package io.aetherwake.sky.content

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class WriterTimingsTest {
    @Test fun worstWallBlockKeepsItsOwnCpuAndWriteTimes() {
        val stats = WriterTimings()
        stats.mixed(10_000_999, 100, 8_400_100)
        stats.written(8_250_000)
        assertEquals(0L, stats.late)
        stats.mixed(10_001_000, 5_000, 805_100)
        stats.written(76_500)
        stats.mixed(900_000, 0, 810_000)
        stats.written(9_100_000)
        assertEquals(3L, stats.blocks)
        assertEquals(1L, stats.late)
        assertEquals(10_001L, stats.mixUs)
        assertEquals(800L, stats.mixCpuUs)
        assertEquals(76L, stats.mixWriteUs)
        assertEquals(8400L, stats.cpuUs)
        assertEquals(9100L, stats.writeUs)
    }

    @Test fun missingOrNonmonotonicCpuTimeDoesNotInventWorkOrLoseCancellation() {
        for (read in listOf<() -> Long>({ -1L }, { error("unsupported") }, { throw UnsatisfiedLinkError() })) {
            val stats = WriterTimings()
            assertEquals(-1L, stats.cpu(read))
            assertEquals(-1L, stats.cpu { fail("must disable an unavailable clock"); 5L })
            stats.mixed(20_000_000, -1L, -1L)
            assertEquals(-1L, stats.mixCpuUs)
            stats.mixed(30_000_000, 35L, 22L)
            assertEquals(-1L, stats.cpuUs)
            assertEquals(2L, stats.late)
        }
        val cancelled = CancellationException()
        assertSame(cancelled, assertThrows(CancellationException::class.java) {
            WriterTimings().cpu { throw cancelled }
        })
    }
}
