package com.fantamomo.sow.server.utils

import io.ktor.server.application.*
import io.ktor.server.plugins.ratelimit.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration

/** Picks what a limit counts against: the client IP, the watch's access token, the whole server, ... */
typealias RequestKey = suspend (ApplicationCall) -> Any

/**
 * A named limit for incoming requests: [limit] requests per [per], with bursts of up to [burst].
 *
 * Every key (see [key]) gets its own [TokenBucket]. A bucket is dropped once it is full again, so idle
 * clients cost no memory.
 *
 * Two ways to use it:
 * - on routes, through Ktor's RateLimit plugin: `rateLimited(RateLimiter.Inbound.WATCH_SEND) { ... }`.
 *   Over the limit, the request gets 429 with a Retry-After header.
 * - by hand, with [tryAcquire], where the key is only known inside the handler (Slack team after the
 *   signature check, relay push key from the body) or where a 429 would be wrong (Slack events).
 */
class InboundRateLimiter(
    val name: String,
    val limit: Int,
    val per: Duration,
    val burst: Int = limit,
    val key: RequestKey = { },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(limit > 0) { "$name: limit must be greater than 0" }
        require(burst > 0) { "$name: burst must be greater than 0" }
        require(per.isPositive() && per.isFinite()) { "$name: per must be positive and finite" }
    }

    val rateLimitName = RateLimitName(name)

    /** Time in which one request is given back. */
    val refillInterval: Duration = per / limit

    private val buckets = ConcurrentHashMap<Any, TokenBucket>()
    private val lastSweep = AtomicLong(clock())

    /** Takes [weight] tokens from the bucket of [key]. */
    fun consume(key: Any, weight: Int = 1): RateLimiter.State {
        sweepIfDue()
        var state: RateLimiter.State? = null
        // compute() holds the map's lock for this key, so a sweep cannot drop the bucket while it is used
        buckets.compute(key) { _, bucket ->
            (bucket ?: TokenBucket(burst, refillInterval, clock)).also { state = it.consume(weight) }
        }
        return state!!
    }

    fun tryAcquire(key: Any, weight: Int = 1): Boolean = consume(key, weight) is RateLimiter.State.Available

    /** Tokens left for [key] without taking any. */
    fun available(key: Any): Int = buckets[key]?.available() ?: burst

    /** Forgets [key], so it starts with a full bucket again. */
    fun reset(key: Any) {
        buckets.remove(key)
    }

    fun clear() = buckets.clear()

    /** Keys that currently have a bucket that is not full. */
    val trackedKeys: Int get() = buckets.size

    /** Drops full buckets, at most once per [SWEEP_INTERVAL_MILLIS]. */
    fun sweep() {
        lastSweep.set(clock())
        for (key in buckets.keys) {
            buckets.computeIfPresent(key) { _, bucket -> bucket.takeUnless { it.isFull() } }
        }
    }

    private fun sweepIfDue() {
        val last = lastSweep.get()
        if (clock() - last >= SWEEP_INTERVAL_MILLIS && lastSweep.compareAndSet(last, clock())) {
            sweep()
        }
    }

    internal fun forKey(key: Any): RateLimiter = object : RateLimiter {
        override suspend fun tryConsume(tokens: Int): RateLimiter.State = consume(key, tokens)
    }

    override fun toString(): String = "InboundRateLimiter($name: $limit per $per, burst $burst)"

    private companion object {
        const val SWEEP_INTERVAL_MILLIS = 60_000L
    }
}
