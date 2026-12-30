package com.fantamomo.sow.slack.plugin

import com.fantamomo.sow.slack.SlackHttpException
import com.fantamomo.sow.slack.SlackRateLimitedException
import com.fantamomo.sow.slack.client.plugins.SlackPhase
import com.fantamomo.sow.slack.client.plugins.SlackPlugin
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.method.SlackDsl
import io.ktor.http.*
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Retries calls Slack did not process:
 * - a 429, after `Retry-After`, for every method (Slack did not run it);
 * - a network error or 5xx, with backoff, only for read-only methods (a write may have gone through,
 *   so repeating it could post a message twice).
 */
object SlackRetry : SlackPlugin<SlackRetry.Config> {

    @SlackDsl
    class Config {
        var maxRetries: Int = 3

        /** A 429 asking to wait longer than this fails right away with [SlackRateLimitedException]. */
        var maxWait: Duration = 2.minutes

        /** Retry read-only methods after network errors and 5xx answers. */
        var retryServerErrors: Boolean = true

        /** Backoff for network errors and 5xx: [baseDelay] × 2^(attempt-1), at most [maxWait]. */
        var baseDelay: Duration = 500.milliseconds
    }

    override val key: String = "SlackRetry"

    override fun createConfig(): Config = Config()

    override fun install(config: Config, scope: SlackPluginScope) {
        require(config.maxRetries >= 0) { "maxRetries must not be negative" }
        scope.intercept(SlackPhase.Retry) { call, next ->
            var attempt = 0
            while (true) {
                val response = try {
                    next(call)
                } catch (e: SlackHttpException) {
                    val retryable = call.method.readOnly && config.retryServerErrors &&
                            (e.status == null || e.status >= 500)
                    if (!retryable || attempt >= config.maxRetries) throw e
                    attempt++
                    delay(minOf(config.baseDelay * (1 shl (attempt - 1).coerceAtMost(16)), config.maxWait))
                    continue
                }
                if (response.status != HttpStatusCode.TooManyRequests) return@intercept response

                val wait = response.retryAfter ?: 30.seconds
                if (attempt >= config.maxRetries || wait > config.maxWait) {
                    throw SlackRateLimitedException(call.method.name, wait)
                }
                attempt++
                delay(wait)
            }
            // interesting, it shows an error if we remove this, because the return type would be Unit (from the while loop),
            // so we add it, but then it says the code is unreachable, so we need to add the Suppress
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }
}
