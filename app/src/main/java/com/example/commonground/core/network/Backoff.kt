package com.example.commonground.core.network

import kotlin.random.Random

/**
 * Waiting time between reconnect attempts: 1 s, 2 s, 4 s … up to [maxMs], with random jitter so
 * thousands of phones don't all reconnect in the same second after a server restart.
 * A connection that stayed up for [stableMs] counts as healthy and starts the sequence again.
 */
class Backoff(
    private val baseMs: Long = 1_000L,
    private val maxMs: Long = 60_000L,
    private val stableMs: Long = 30_000L,
    private val random: Random = Random.Default
) {
    private var attempt = 0

    /** The delay before the next attempt. [connectedForMs] is how long the last connection lasted. */
    fun nextDelay(connectedForMs: Long): Long {
        if (connectedForMs >= stableMs) attempt = 0
        val ceiling = (baseMs shl attempt.coerceAtMost(MAX_SHIFT)).coerceAtMost(maxMs)
        attempt++
        // "Equal jitter": at least half the ceiling, at most the ceiling.
        return ceiling / 2 + random.nextLong(ceiling / 2 + 1)
    }

    fun reset() {
        attempt = 0
    }

    private companion object {
        const val MAX_SHIFT = 16
    }
}
