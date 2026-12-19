package com.example.commonground

import com.example.commonground.core.network.Backoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Reconnect backoff: the delays stay in the equal-jitter band, grow, cap, and reset. */
class BackoffTest {

    private val base = 1_000L
    private val max = 60_000L
    private val stable = 30_000L

    private fun fresh(seed: Int = 1) = Backoff(base, max, stable, Random(seed))

    @Test fun firstDelayIsWithinHalfOfBase() {
        // attempt 0: ceiling = base, so delay is in [base/2, base].
        repeat(200) { seed ->
            val delay = fresh(seed).nextDelay(connectedForMs = 0)
            assertTrue("delay=$delay", delay in (base / 2)..base)
        }
    }

    @Test fun delaysGrowAndStayInBand() {
        val backoff = fresh()
        // Expected ceilings: 1s, 2s, 4s, 8s ... doubling until the max.
        var ceiling = base
        repeat(12) {
            val delay = backoff.nextDelay(connectedForMs = 0)
            assertTrue("delay=$delay ceiling=$ceiling", delay in (ceiling / 2)..ceiling)
            ceiling = (ceiling * 2).coerceAtMost(max)
        }
    }

    @Test fun neverExceedsMax() {
        val backoff = fresh()
        var biggest = 0L
        repeat(100) { biggest = maxOf(biggest, backoff.nextDelay(0)) }
        assertTrue("biggest=$biggest", biggest <= max)
    }

    @Test fun aStableConnectionResetsTheSequence() {
        val backoff = fresh()
        repeat(10) { backoff.nextDelay(0) } // climb to the ceiling
        // A connection that lasted at least the stable window starts over from the base.
        val afterStable = backoff.nextDelay(connectedForMs = stable)
        assertTrue("afterStable=$afterStable", afterStable in (base / 2)..base)
    }

    @Test fun resetBringsItBackToTheBase() {
        val backoff = fresh()
        repeat(8) { backoff.nextDelay(0) }
        backoff.reset()
        val delay = backoff.nextDelay(0)
        assertTrue("delay=$delay", delay in (base / 2)..base)
    }

    @Test fun aShortConnectionDoesNotReset() {
        val backoff = fresh()
        backoff.nextDelay(0)                       // ceiling now 2s
        val second = backoff.nextDelay(connectedForMs = stable - 1)
        assertTrue("second=$second", second > base) // still climbing, not reset
    }

    @Test fun zeroJitterGivesHalfTheCeiling() {
        val always0 = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextLong(until: Long) = 0L
        }
        val backoff = Backoff(base, max, stable, always0)
        assertEquals(base / 2, backoff.nextDelay(0))
    }
}
