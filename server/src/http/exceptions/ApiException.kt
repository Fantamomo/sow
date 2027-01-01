package com.fantamomo.sow.server.http.exceptions

import io.ktor.http.*
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration

open class ApiException(
    val status: HttpStatusCode,
    val error: String,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(if (detail == null) error else "$error: $detail", cause) {

    init {
        require(status.value in 400..599) { "ApiException needs an error status, got $status" }
        require(error.isNotEmpty() && error.all { it.isLowerCase() || it.isDigit() || it == '_' }) {
            "error must be a snake_case code, got '$error'"
        }
    }

    open val headers: Map<String, String> get() = emptyMap()

    open val fields: Map<String, JsonElement> get() = emptyMap()

    val isServerError: Boolean get() = status.value >= 500

    // 400 errors

    /** The request as a whole is malformed. */
    open class InvalidRequest(detail: String? = null, cause: Throwable? = null) :
        ApiException(HttpStatusCode.BadRequest, "invalid_request", detail, cause)

    /** The arguments are understood but not valid, e.g. a number out of range. */
    open class InvalidArguments(detail: String? = null, cause: Throwable? = null) :
        ApiException(HttpStatusCode.BadRequest, "invalid_arguments", detail, cause)

    /** A required query, path or form parameter is missing. */
    open class MissingParameter(val parameter: String) :
        ApiException(HttpStatusCode.BadRequest, "missing_parameter", "The parameter '$parameter' is required.") {
        override val fields get() = mapOf("parameter" to JsonPrimitive(parameter))
    }

    /** A parameter is there but cannot be read, e.g. `abc` where a number is expected. */
    open class InvalidParameter(val parameter: String, expected: String? = null, cause: Throwable? = null) :
        ApiException(
            HttpStatusCode.BadRequest, "invalid_parameter",
            if (expected == null) "The parameter '$parameter' is invalid." else "The parameter '$parameter' must be $expected.",
            cause,
        ) {
        override val fields get() = mapOf("parameter" to JsonPrimitive(parameter))
    }

    /** The request body cannot be read: no valid JSON, or not the expected shape. */
    open class InvalidBody(detail: String? = "The request body is not valid JSON or does not have the expected fields.", cause: Throwable? = null) :
        ApiException(HttpStatusCode.BadRequest, "invalid_body", detail, cause)

    // 401 / 403

    /** No credentials were sent. */
    open class NotAuthed(detail: String? = "This method needs authentication.") :
        ApiException(HttpStatusCode.Unauthorized, "not_authed", detail) {
        override val headers get() = mapOf(HttpHeaders.WWWAuthenticate to "Bearer")
    }

    /** The credentials are wrong, expired or revoked. */
    open class InvalidAuth(detail: String? = "The credentials are not valid.") :
        ApiException(HttpStatusCode.Unauthorized, "invalid_auth", detail) {
        override val headers get() = mapOf(HttpHeaders.WWWAuthenticate to "Bearer error=\"invalid_token\"")
    }

    /** Authenticated, but not allowed to do this. */
    open class NotAllowed(detail: String? = "You are not allowed to do this.") :
        ApiException(HttpStatusCode.Forbidden, "not_allowed", detail)

    // 404 / 409

    /** A thing the request refers to does not exist. [error] is e.g. `user_not_found`. */
    open class NotFound(error: String = "not_found", detail: String? = null) :
        ApiException(HttpStatusCode.NotFound, error, detail)

    /** The request conflicts with the current state, e.g. the thing already exists. */
    open class Conflict(error: String = "conflict", detail: String? = null) :
        ApiException(HttpStatusCode.Conflict, error, detail)

    // 413 / 415

    open class RequestTooLarge(val limitBytes: Long?) :
        ApiException(
            HttpStatusCode.PayloadTooLarge, "request_too_large",
            if (limitBytes == null) "The request body is too large." else "The request body is larger than the limit of $limitBytes bytes.",
        ) {
        override val fields get() = limitBytes?.let { mapOf("limit_bytes" to JsonPrimitive(it)) } ?: emptyMap()
    }

    open class UnsupportedMediaType(detail: String? = "The Content-Type of the request is not supported here.") :
        ApiException(HttpStatusCode.UnsupportedMediaType, "unsupported_media_type", detail)

    // 429 / 5xx

    /** Too many requests */
    open class Ratelimited(val retryAfter: Duration? = null) :
        ApiException(
            HttpStatusCode.TooManyRequests, "ratelimited",
            if (retryAfter == null) "Too many requests, slow down." else "Too many requests, try again in ${retryAfter.ceilSeconds()} seconds.",
        ) {
        override val headers get() = retryAfter?.let { mapOf(HttpHeaders.RetryAfter to it.ceilSeconds().toString()) } ?: emptyMap()
        override val fields get() = retryAfter?.let { mapOf("retry_after" to JsonPrimitive(it.ceilSeconds())) } ?: emptyMap()
    }

    /**
     * Something failed on our side and we know what. [detail] is what the client may know about it,
     * [cause] the internal reason (logged with its stack trace, never sent).
     */
    open class Internal(detail: String? = null, cause: Throwable? = null) :
        ApiException(HttpStatusCode.InternalServerError, "internal_error", detail ?: INTERNAL_DETAIL, cause)

    /** A dependency (database, Slack, ...) is unavailable for now. */
    open class Unavailable(detail: String? = "The service is unavailable right now, try again later.", val retryAfter: Duration? = null, cause: Throwable? = null) :
        ApiException(HttpStatusCode.ServiceUnavailable, "service_unavailable", detail, cause) {
        override val headers get() = retryAfter?.let { mapOf(HttpHeaders.RetryAfter to it.ceilSeconds().toString()) } ?: emptyMap()
        override val fields get() = retryAfter?.let { mapOf("retry_after" to JsonPrimitive(it.ceilSeconds())) } ?: emptyMap()
    }

    companion object {
        internal const val INTERNAL_DETAIL =
            "Something went wrong on our side. If it keeps happening, please report it with the request_id."
    }
}

private fun Duration.ceilSeconds(): Long = (inWholeMilliseconds + 999).coerceAtLeast(0) / 1000
