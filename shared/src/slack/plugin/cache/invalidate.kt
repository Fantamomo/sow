package com.fantamomo.sow.slack.plugin.cache

import com.fantamomo.sow.slack.method.SlackMethod

/**
 * Forgets the answers of [method] in [scope] whose parameters contain all of [match], e.g. after posting:
 * `store.invalidate(slack.cacheScope, Conversations.History, "channel" to channel.value)`.
 */
suspend fun SlackCacheStore.invalidate(scope: String, method: SlackMethod<*, *>, vararg match: Pair<String, String>) =
    invalidate { key -> key.scope == scope && key.method == method.name && match.all { [k, v] -> key.params[k] == v } }

/** Forgets every answer of one client. */
suspend fun SlackCacheStore.invalidateScope(scope: String) = invalidate { it.scope == scope }