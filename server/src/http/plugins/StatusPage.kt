package com.fantamomo.sow.server.http.plugins

import com.fantamomo.sow.server.http.exceptions.ApiException
import com.fantamomo.sow.server.http.exceptions.forStatus
import com.fantamomo.sow.server.http.exceptions.toApiException
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory

// yeah, i know this is the package of com.fantamomo.sow.server.http.plugins but this logger name just makes so much more sense
private val logger = LoggerFactory.getLogger("com.fantamomo.sow.server.http.Exceptions")

private val ERROR_STATUSES = HttpStatusCode.allStatusCodes.filter { it.value >= 400 }.toTypedArray()

fun Application.installStatusPage() {
    install(StatusPages) {
        unhandled { call ->
            call.respondApiError(
                ApiException.NotFound(
                    "method_not_found",
                    "There is no ${call.request.httpMethod.value} method at this path.",
                )
            )
        }

        exception<Throwable> { call, cause ->
            // the client is gone or the server stops: nobody to answer
            if (cause is CancellationException) throw cause

            val api = cause.toApiException()
            if (api == null) {
                logger.error("Unhandled exception in {} {}", call.request.httpMethod.value, call.request.path(), cause)
            } else if (api.isServerError) {
                logger.error("{} {} failed: {}", call.request.httpMethod.value, call.request.path(), api.message, api.cause ?: cause.takeIf { it !== api })
            } else {
                logger.debug("{} {} -> {} {}", call.request.httpMethod.value, call.request.path(), api.status.value, api.message)
            }

            if (call.response.isCommitted) {
                logger.debug("Response of {} already started, the error is not sent", call.request.path())
                return@exception
            }
            val error = api ?: ApiException.Internal(cause = cause)
            if (call.attributes.contains(PlainErrorsKey)) {
                call.appendHeaders(error)
                call.respond(error.status)
                return@exception
            }
            // the log has the stack trace under the request id; the client only gets the id
            call.respondApiError(error)
        }

        status(*ERROR_STATUSES) { status ->
            // a body of its own is meant as it is
            if (content !is OutgoingContent.NoContent) return@status
            if (call.attributes.contains(PlainErrorsKey)) return@status
            call.respondApiError(forStatus(status, call.response.headers.allValues()))
        }
    }
}

suspend fun ApplicationCall.respondApiError(error: ApiException) {
    appendHeaders(error)
    val body = buildJsonObject {
        put("ok", false)
        put("error", error.error)
        error.detail?.let { put("detail", it) }
        callId?.let { put("request_id", it) }
        for ((key, value) in error.fields) {
            if (key !in RESERVED_KEYS) put(key, value)
        }
    }
    respondText(Json.encodeToString(body), ContentType.Application.Json, error.status)
}

suspend fun ApplicationCall.respondError(status: HttpStatusCode, error: String, detail: String? = null) =
    respondApiError(ApiException(status, error, detail))

private fun ApplicationCall.appendHeaders(error: ApiException) {
    for ([name, value] in error.headers) {
        // e.g. Retry-After set by the RateLimit plugin before the body was added
        response.headers.appendIfAbsent(name, value, safeOnly = false)
    }
}

private val PlainErrorsKey = AttributeKey<Unit>("PlainErrorResponses")

private val PlainErrors = createRouteScopedPlugin("PlainErrorResponses") {
    onCall { call -> call.attributes.put(PlainErrorsKey, Unit) }
}

/**
 * Error responses of the routes in [build] keep their own form: a bare status stays without a body,
 * and an exception is answered with its status and headers only (still logged). For callers that
 * are no API clients and expect no JSON, such as Slack.
 *
 * Errors raised before routing, such as a Content-Length over the body limit, don't know the route
 * yet and still get the JSON body; their status is the same.
 */
fun Route.plainErrorResponses(build: Route.() -> Unit): Route {
    val route = createChild(PlainErrorsSelector)
    route.install(PlainErrors)
    route.build()
    return route
}

private object PlainErrorsSelector : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int) =
        RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(plain errors)"
}

private val RESERVED_KEYS = setOf("ok", "error", "detail", "request_id")
