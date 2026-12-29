package com.fantamomo.sow.server.utils

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Counts only failures (wrong token, bad Slack signature, unknown push key) and blocks a key for
 * [blockFor] once it has more than [maxFailures] of them within [window].
 *
 * Successful requests cost nothing, so a normal client is never affected. Check [blockedFor] before
 * doing the work and call [recordFailure] when it fails. Routes can use `failureGuard(...)` for the check.
 */
class FailureLimiter(
    val name: String,
    val maxFailures: Int,
    val window: Duration,
    val blockFor: Duration,
    val key: RequestKey = { },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val failures = InboundRateLimiter(name, maxFailures, window, clock = clock)
    private val blockedUntil = ConcurrentHashMap<Any, Long>()

    /** How much longer [key] is blocked, or null if it is not. */
    fun blockedFor(key: Any): Duration? {
        val until = blockedUntil[key] ?: return null
        val left = until - clock()
        if (left <= 0) {
            blockedUntil.remove(key, until)
            return null
        }
        return left.milliseconds
    }

    fun isBlocked(key: Any): Boolean = blockedFor(key) != null

    /** Records a failure. Returns true if [key] is blocked now. */
    fun recordFailure(key: Any): Boolean {
        if (isBlocked(key)) return true
        if (failures.tryAcquire(key)) return false
        blockedUntil[key] = clock() + blockFor.inWholeMilliseconds
        failures.reset(key)
        removeExpired()
        return true
    }

    /** Lifts a block and forgets earlier failures, e.g. when the owner unblocks an address. */
    fun reset(key: Any) {
        blockedUntil.remove(key)
        failures.reset(key)
    }

    val blockedKeys: Int get() = blockedUntil.size

    private fun removeExpired() {
        val now = clock()
        blockedUntil.entries.removeIf { it.value <= now }
    }

    override fun toString(): String = "FailureLimiter($name: $maxFailures per $window, block $blockFor)"
}
