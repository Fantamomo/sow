package com.fantamomo.sow.slack.plugin.ratelimit

import com.fantamomo.sow.slack.client.plugins.SlackPhase
import com.fantamomo.sow.slack.client.plugins.SlackPlugin
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.method.SlackDsl
import io.ktor.http.*
import kotlin.time.Duration.Companion.seconds

/** Runs every call through a [SlackRateLimiter]. With [com.fantamomo.sow.slack.plugin.SlackRetry], each retry waits for a permit again. */
object SlackRateLimit : SlackPlugin<SlackRateLimit.Config> {

    @SlackDsl
    class Config {
        var limiter: SlackRateLimiter? = null
    }

    override val key: String = "SlackRateLimit"

    override fun createConfig(): Config = Config()

    override fun install(config: Config, scope: SlackPluginScope) {
        val limiter = requireNotNull(config.limiter) { "SlackRateLimit needs a limiter" }
        scope.intercept(SlackPhase.RateLimit) { call, next ->
            val response = limiter.withPermit(call) { next(call) }
            if (response.status == HttpStatusCode.TooManyRequests) {
                limiter.onRateLimited(call, response.retryAfter ?: 30.seconds)
            }
            response
        }
    }
}