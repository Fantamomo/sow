package com.fantamomo.sow.slack.plugin.cache

import com.fantamomo.sow.slack.client.plugins.SlackPhase
import com.fantamomo.sow.slack.client.plugins.SlackPlugin
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.method.SlackDsl
import io.ktor.http.*
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Serves answers from a [SlackCacheStore] for calls that ask for it with `cache(ttl)` / `refresh(ttl)`.
 * Only read-only methods, and only successful answers, are stored.
 */
object SlackCache : SlackPlugin<SlackCache.Config> {

    @SlackDsl
    class Config {
        var store: SlackCacheStore = MemorySlackCacheStore()
    }

    override val key: String = "SlackCache"

    override fun createConfig(): Config = Config()

    override fun install(config: Config, scope: SlackPluginScope) {
        val store = config.store
        val cacheScope = scope.client.cacheScope
        scope.intercept(SlackPhase.Cache) { call, next ->
            val ttl = call.options.cacheTtl
            if (ttl == null || !call.method.readOnly) return@intercept next(call)

            val key = SlackCacheKey(cacheScope, call.method.name, call.params.toList().sortedBy { it.first }.toMap())
            if (!call.options.refresh) store.get(key)?.let { return@intercept it.copy(fromCache = true) }

            val response = next(call)
            val ok = response.json["ok"]?.jsonPrimitive?.booleanOrNull == true
            if (response.status.isSuccess() && ok) store.put(key, response, ttl)
            response
        }
    }
}