package com.fantamomo.sow.server.http.ratelimit

import com.fantamomo.sow.server.data.Config
import com.fantamomo.sow.server.data.RateLimiter.Inbound
import com.fantamomo.sow.server.data.config.ConfigAccessException
import com.fantamomo.sow.server.http.TrustedProxyHopsKey
import com.fantamomo.sow.server.utils.InboundRateLimiter
import io.ktor.server.application.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.routing.*
import io.ktor.util.*

internal val RateLimitEnabledKey = AttributeKey<Boolean>("RateLimitEnabled")

fun Application.installRateLimit(
    enabled: Boolean = configOr(true) { Config.RateLimit.enabled() },
    trustedProxyHops: Int = configOr(0) { Config.Server.trustedProxyHops() },
    global: InboundRateLimiter? = Inbound.GLOBAL,
    limiters: List<InboundRateLimiter> = Inbound.all,
) {
    attributes.put(TrustedProxyHopsKey, trustedProxyHops)
    attributes.put(RateLimitEnabledKey, enabled)

    // Ktor's plugin refuses to start without a limit; failureGuard and clientIp work without it
    if (global == null && limiters.isEmpty()) return

    install(RateLimit) {
        if (global != null) {
            global {
                use(global, enabled)
            }
        }
        for (limiter in limiters) {
            if (limiter === global) continue
            register(limiter.rateLimitName) {
                use(limiter, enabled)
            }
        }
    }
}

private fun RateLimitProviderConfig.use(limiter: InboundRateLimiter, enabled: Boolean) {
    if (!enabled) {
        rateLimiter { _, _ -> RateLimiter.Unlimited }
        return
    }
    requestKey(limiter.key)
    rateLimiter { _, key -> limiter.forKey(key) }
}

/** Applies all [limiters] to the routes in [build]. A request has to pass every one of them. */
fun Route.rateLimited(vararg limiters: InboundRateLimiter, build: Route.() -> Unit): Route {
    require(limiters.isNotEmpty()) { "rateLimited needs at least one limiter" }
    return limiters.drop(1).fold(rateLimit(limiters.first().rateLimitName) {}) { route, limiter ->
        route.rateLimit(limiter.rateLimitName) {}
    }.apply(build)
}

// for tests
private inline fun <T> configOr(default: T, read: () -> T): T =
    try {
        read()
    } catch (_: ConfigAccessException) {
        default
    }
