package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.data.Config
import com.fantamomo.sow.server.data.RateLimiter.Inbound
import com.fantamomo.sow.server.data.config.ConfigAccessException
import com.fantamomo.sow.server.utils.FailureLimiter
import com.fantamomo.sow.server.utils.InboundRateLimiter
import com.fantamomo.sow.server.utils.RequestKey
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.*
import java.net.InetAddress
import java.security.MessageDigest

private val TrustedProxyHopsKey = AttributeKey<Int>("TrustedProxyHops")
private val RateLimitEnabledKey = AttributeKey<Boolean>("RateLimitEnabled")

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

/**
 * Answers 429 with Retry-After while [limiter] blocks the key of a request. Handlers inside call
 * `limiter.recordFailure(limiter.key(call))` when a request fails, e.g. on a wrong token.
 */
fun Route.failureGuard(limiter: FailureLimiter, build: Route.() -> Unit): Route {
    val route = createChild(FailureGuardSelector(limiter.name))
    route.install(createRouteScopedPlugin("FailureGuard:${limiter.name}") {
        onCall { call ->
            if (call.application.attributes.getOrNull(RateLimitEnabledKey) == false) return@onCall
            val blockedFor = limiter.blockedFor(limiter.key(call)) ?: return@onCall
            call.response.header(HttpHeaders.RetryAfter, ((blockedFor.inWholeMilliseconds + 999) / 1000).toString())
            call.respond(HttpStatusCode.TooManyRequests)
        }
    })
    route.build()
    return route
}

private class FailureGuardSelector(private val name: String) : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int) =
        RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(FailureGuard $name)"
}

object RateLimitKeys {
    /** One bucket for the whole server. */
    val Server: RequestKey = { }

    /** One bucket per client IP, and per /64 network for IPv6, since one connection usually owns a whole /64. */
    val ClientIp: RequestKey = { call -> "ip:" + call.clientIp() }

    /**
     * One bucket per access token, so watches behind the same mobile network IP do not share a limit.
     * Requests without a token count against their IP.
     */
    val AccessToken: RequestKey = { call ->
        call.bearerToken()?.let { "token:" + sha256(it) } ?: ("ip:" + call.clientIp())
    }
}

/**
 * The client's IP address. Behind [Config.Server.trustedProxyHops] proxies it is read from
 * X-Forwarded-For: each proxy appends the address it got the request from, so the entry added by the
 * outermost trusted proxy is the client. Entries before it can be forged by the client and are ignored.
 * IPv6 addresses are shortened to their /64 network.
 */
fun ApplicationCall.clientIp(): String {
    val hops = application.attributes.getOrNull(TrustedProxyHopsKey) ?: 0
    val address = if (hops == 0) {
        request.local.remoteAddress
    } else {
        val chain = request.headers.getAll(HttpHeaders.XForwardedFor).orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        chain.getOrNull(chain.size - hops) ?: request.local.remoteAddress
    }
    return normalizeIp(address)
}

internal fun normalizeIp(address: String): String {
    var host = address.trim().removePrefix("[").substringBefore(']').substringBefore('%')
    // IPv4 with a port, as some proxies write it
    if (host.count { it == ':' } == 1 && '.' in host) host = host.substringBefore(':')
    if (':' !in host) return host
    // a literal with ':' is parsed, never looked up in DNS
    val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return host
    if (bytes.size != 16) return InetAddress.getByAddress(bytes).hostAddress
    bytes.fill(0, 8, 16)
    return InetAddress.getByAddress(bytes).hostAddress + "/64"
}

private fun ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substring(7)
        ?.trim()
        ?.ifEmpty { null }

private fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).copyOf(16).toHexString()

// for tests
private inline fun <T> configOr(default: T, read: () -> T): T =
    try {
        read()
    } catch (_: ConfigAccessException) {
        default
    }
