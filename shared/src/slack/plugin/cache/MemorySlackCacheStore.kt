package com.fantamomo.sow.slack.plugin.cache

import com.fantamomo.sow.slack.engine.SlackRawResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * An in-memory store that forgets the least recently used entry beyond [maxEntries]. Expired entries
 * are dropped when read. Safe to share between coroutines and threads.
 */
class MemorySlackCacheStore(
    private val maxEntries: Int = 5_000,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : SlackCacheStore {

    init {
        require(maxEntries > 0) { "maxEntries must be greater than 0" }
    }

    private class Entry(val value: SlackRawResponse, val expiresAt: ComparableTimeMark?)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<SlackCacheKey, Entry>() // insertion order = recency order

    override suspend fun get(key: SlackCacheKey): SlackRawResponse? = mutex.withLock {
        val entry = entries.remove(key) ?: return null
        if (entry.expiresAt != null && entry.expiresAt.hasPassedNow()) return null
        entries[key] = entry // most recently used goes last
        entry.value
    }

    override suspend fun put(key: SlackCacheKey, value: SlackRawResponse, ttl: Duration) {
        if (!ttl.isPositive()) return
        val expiresAt = if (ttl.isInfinite()) null else timeSource.markNow() + ttl
        mutex.withLock {
            entries.remove(key)
            entries[key] = Entry(value, expiresAt)
            while (entries.size > maxEntries) entries.remove(entries.keys.first())
        }
    }

    override suspend fun invalidate(predicate: (SlackCacheKey) -> Boolean) {
        mutex.withLock { entries.keys.filter(predicate).forEach { entries.remove(it) } }
    }

    suspend fun size(): Int = mutex.withLock { entries.size }
}