package com.fantamomo.sow.slack

import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.scope.ScopeRequirement
import com.fantamomo.sow.slack.scope.SlackPermissions
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Duration

// Messages name the method and what went wrong

/** Base of every error a Slack call throws. Catch this to handle all of them. */
sealed class SlackException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The Web API method, e.g. `chat.postMessage`. */
    abstract val method: String
}

/**
 * Slack answered with `ok: false`. [error] is Slack's code, e.g. `channel_not_found`, `not_in_channel`,
 * `invalid_auth`, `token_revoked`, `missing_scope`.
 */
class SlackApiException(
    override val method: String,
    val error: String,
    val response: JsonObject,
    /** `X-Slack-Req-Id`, to look the request up with Slack. */
    val requestId: String? = null,
) : SlackException("$method: $error") {

    /** With `missing_scope`: the scope the token lacks. */
    val neededScope: String? get() = response["needed"]?.jsonPrimitive?.contentOrNull

    /** The token is no longer usable; the user has to sign in again. */
    val isAuthError: Boolean get() = error in AUTH_ERRORS

    private companion object {
        val AUTH_ERRORS = setOf("not_authed", "invalid_auth", "token_revoked", "token_expired", "account_inactive")
    }
}

/** No usable answer: network error, timeout, an HTTP status other than 2xx/429, or a body that is not JSON. */
class SlackHttpException(
    override val method: String,
    /** The HTTP status, or null if no answer arrived at all. */
    val status: Int?,
    message: String,
    cause: Throwable? = null,
) : SlackException("$method: $message", cause)

/** Slack answered 429 and no retry was left (or allowed). */
class SlackRateLimitedException(
    override val method: String,
    val retryAfter: Duration,
) : SlackException("$method: rate limited, retry after $retryAfter")

/** Slack answered `ok: true`, but the answer does not have the expected shape. */
class SlackDecodeException(
    override val method: String,
    message: String,
    cause: Throwable? = null,
) : SlackException("$method: $message", cause)

/** The call was refused before sending: a required parameter is missing or a value is not allowed. */
class SlackInvalidRequestException(
    override val method: String,
    message: String,
    cause: Throwable? = null,
) : SlackException("$method: $message", cause)

/** The token's known scopes do not satisfy [required]. Thrown before sending. */
class SlackMissingScopeException(
    override val method: String,
    val required: ScopeRequirement,
    val permissions: SlackPermissions,
) : SlackException("$method: needs $required")

/** This kind of token cannot call the method (e.g. an `xapp-` token for `chat.postMessage`). Thrown before sending. */
class SlackTokenTypeException(
    override val method: String,
    val tokenType: TokenType,
    val allowed: Set<TokenType>,
) : SlackException("$method: cannot be called with a ${tokenType.name.lowercase()} token (allowed: ${allowed.joinToString { it.name.lowercase() }})")
