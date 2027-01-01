package com.fantamomo.sow.server.http.exceptions

import io.ktor.http.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.SerializationException
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalSerializationApi::class)
fun Throwable.toApiException(): ApiException? {
    causeChain()
        .firstNotNullOfOrNull { it as? ApiException }
        ?.let { return it }

    // only inside Ktor's wrapper is a SerializationException about the request; elsewhere it is our bug
    val requestCauses = if (this is BadRequestException) causeChain() else sequenceOf(this)
    for (cause in requestCauses) {
        when (cause) {
            is MissingRequestParameterException -> return ApiException.MissingParameter(cause.parameterName)
            is ParameterConversionException -> return ApiException.InvalidParameter(cause.parameterName, describeType(cause.type), cause)
            is PayloadTooLargeException -> return ApiException.RequestTooLarge(cause.limitBytes())
            is UnsupportedMediaTypeException -> return ApiException.UnsupportedMediaType(cause.message)
            is CannotTransformContentToTypeException -> return ApiException.UnsupportedMediaType()
            is MissingFieldException -> if (cause !== this) return ApiException.InvalidBody(
                "The request body is missing the field(s): ${cause.missingFields.joinToString()}.", cause,
            )
            is SerializationException -> if (cause !== this) return ApiException.InvalidBody(cause = cause)
        }
    }

    return when (this) {
        // Ktor's own ones without a cause are about headers ("Illegal Content-Type format: ...") and
        // ours are written for the client; a wrapped one may describe our types, so it stays generic
        is BadRequestException -> ApiException.InvalidRequest(if (wrapsAnother()) null else message, this)
        is NotFoundException -> ApiException.NotFound(detail = message)
        else -> defaultExceptionStatusCode(this)?.let { forStatus(it, headers = Headers.Empty) }
    }
}

fun forStatus(status: HttpStatusCode, headers: Headers): ApiException {
    val retryAfter = headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.seconds
    return when (status) {
        HttpStatusCode.BadRequest -> ApiException.InvalidRequest()
        // no WWW-Authenticate: the route knows its scheme, we do not
        HttpStatusCode.Unauthorized -> ApiException(status, "invalid_auth", "This request needs valid authentication.")
        HttpStatusCode.Forbidden -> ApiException.NotAllowed()
        HttpStatusCode.NotFound -> ApiException.NotFound()
        HttpStatusCode.PayloadTooLarge -> ApiException.RequestTooLarge(null)
        HttpStatusCode.UnsupportedMediaType -> ApiException.UnsupportedMediaType()
        HttpStatusCode.TooManyRequests -> ApiException.Ratelimited(retryAfter)
        HttpStatusCode.InternalServerError -> ApiException.Internal()
        HttpStatusCode.ServiceUnavailable -> ApiException.Unavailable(retryAfter = retryAfter)
        HttpStatusCode.GatewayTimeout -> ApiException(status, "timeout", "The request took too long, try again later.")
        else -> ApiException(status, errorCodeOf(status), null)
    }
}

internal fun errorCodeOf(status: HttpStatusCode): String =
    status.description.lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .ifEmpty { if (status.value >= 500) "server_error" else "client_error" }

private fun Throwable.wrapsAnother(): Boolean =
    causeChain().drop(1).any { it.javaClass != javaClass || it.message != message }

private fun Throwable.causeChain(): Sequence<Throwable> {
    val seen = HashSet<Throwable>()
    return generateSequence(this) { it.cause }.takeWhile { seen.add(it) }.take(16)
}

private fun PayloadTooLargeException.limitBytes(): Long? =
    message?.let { Regex("""limit of (\d+) bytes""").find(it) }?.groupValues?.get(1)?.toLongOrNull()

private fun describeType(type: String): String? = when (type.substringAfterLast('.')) {
    "Int", "Long", "Short", "Byte" -> "a whole number"
    "Double", "Float" -> "a number"
    "Boolean" -> "true or false"
    "UUID", "Uuid" -> "a UUID"
    "Instant" -> "a timestamp"
    else -> null
}
