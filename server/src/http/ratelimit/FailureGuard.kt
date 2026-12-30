package com.fantamomo.sow.server.http.ratelimit

import com.fantamomo.sow.server.utils.FailureLimiter
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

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
