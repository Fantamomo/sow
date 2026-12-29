package com.fantamomo.sow.server.utils

import io.ktor.server.plugins.ratelimit.RateLimiter
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A token bucket: holds up to [capacity] tokens and gains one token every [refillInterval].
 *
 * Unlike Ktor's default limiter, which refills everything at once at the end of a period (and so allows
 * twice the limit around the period boundary), tokens come back continuously. [capacity] is the burst a
 * client may use at once, `1 / refillInterval` the rate it can keep up.
 *
 * Thread-safe. A new bucket starts full.
 */
class TokenBucket(
    val capacity: Int,
    val refillInterval: Duration,
    private val clock: () -> Long = System::currentTimeMillis,
) : RateLimiter {

    init {
        require(capacity > 0) { "capacity must be greater than 0" }
        require(refillInterval.isPositive() && refillInterval.isFinite()) { "refillInterval must be positive and finite" }
    }

    private val intervalMillis: Double = refillInterval.inWholeNanoseconds / 1_000_000.0

    private var tokens: Double = capacity.toDouble()
    private var lastRefill: Long = clock()

    /** Takes [tokens] tokens if there are enough, otherwise takes nothing. */
    @Synchronized
    fun consume(tokens: Int = 1): RateLimiter.State {
        require(tokens >= 0) { "tokens must not be negative" }
        val now = refill()
        if (tokens > capacity) {
            // can never succeed; report the time to a full bucket instead of an infinite wait
            return RateLimiter.State.Exhausted(millis(capacity - this.tokens))
        }
        if (this.tokens + EPSILON < tokens) {
            return RateLimiter.State.Exhausted(millis(tokens - this.tokens))
        }
        this.tokens = (this.tokens - tokens).coerceAtLeast(0.0)
        return RateLimiter.State.Available(
            remainingTokens = floor(this.tokens + EPSILON).toInt(),
            limit = capacity,
            refillAtTimeMillis = now + ceil((capacity - this.tokens) * intervalMillis).toLong(),
        )
    }

    override suspend fun tryConsume(tokens: Int): RateLimiter.State = consume(tokens)

    fun tryAcquire(tokens: Int = 1): Boolean = consume(tokens) is RateLimiter.State.Available

    /** Waits until [tokens] tokens are available and takes them. For outbound calls, which should wait rather than fail. */
    suspend fun acquire(tokens: Int = 1) {
        require(tokens <= capacity) { "cannot acquire $tokens tokens from a bucket of $capacity" }
        while (true) {
            when (val state = consume(tokens)) {
                is RateLimiter.State.Available -> return
                is RateLimiter.State.Exhausted -> delay(state.toWait.coerceAtLeast(1.milliseconds))
            }
        }
    }

    /** Tokens currently available, rounded down. */
    @Synchronized
    fun available(): Int {
        refill()
        return floor(tokens + EPSILON).toInt()
    }

    /** True when the bucket is full again, which means forgetting it changes nothing. */
    @Synchronized
    fun isFull(): Boolean {
        refill()
        return tokens + EPSILON >= capacity
    }

    private fun refill(): Long {
        val now = clock()
        if (now > lastRefill) {
            tokens = min(capacity.toDouble(), tokens + (now - lastRefill) / intervalMillis)
            lastRefill = now
        }
        return now
    }

    private fun millis(missingTokens: Double): Duration =
        ceil(missingTokens * intervalMillis).toLong().coerceAtLeast(1).milliseconds

    override fun toString(): String = "TokenBucket(capacity=$capacity, refillInterval=$refillInterval)"

    private companion object {
        const val EPSILON = 1e-9
    }
}
