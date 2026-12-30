package com.fantamomo.sow.slack.plugin.cache

import com.fantamomo.sow.slack.engine.SlackRawResponse
import kotlin.time.Duration

/**
 * Stores whole answers (status, headers, JSON), so one store serves every method. Implement it for a
 * shared store (Redis, a database); [MemorySlackCacheStore] keeps them in memory.
 */
interface SlackCacheStore {
    /** The stored answer, or null if there is none or it expired. */
    suspend fun get(key: SlackCacheKey): SlackRawResponse?

    suspend fun put(key: SlackCacheKey, value: SlackRawResponse, ttl: Duration)

    /** Removes every entry [predicate] matches. */
    suspend fun invalidate(predicate: (SlackCacheKey) -> Boolean)

    suspend fun clear() = invalidate { true }
}