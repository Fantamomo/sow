package com.fantamomo.sow.server.http.slack

import com.fantamomo.sow.server.utils.FailureLimiter
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.*
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Checks Slack's request signature: `X-Slack-Signature` is `v0=` and the hex HMAC-SHA256, keyed with the
 * app's signing secret, of `v0:{X-Slack-Request-Timestamp}:{raw body}`. Requests older (or newer) than
 * [maxAge] are refused, so a recorded request cannot be replayed.
 */
class SlackSignatureVerifier(
    signingSecret: String,
    private val maxAge: Duration = 5.minutes,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(signingSecret.isNotBlank()) { "Slack signing secret must not be blank" }
    }

    private val key = SecretKeySpec(signingSecret.toByteArray(), "HmacSHA256")

    enum class Result { VALID, MISSING, MALFORMED, EXPIRED, INVALID }

    fun verify(timestamp: String?, signature: String?, body: ByteArray): Result {
        if (timestamp.isNullOrEmpty() || signature.isNullOrEmpty()) return Result.MISSING
        val seconds = timestamp.toLongOrNull() ?: return Result.MALFORMED
        val now = clock() / 1000
        if (seconds !in (now - maxAge.inWholeSeconds)..(now + maxAge.inWholeSeconds)) return Result.EXPIRED
        // v0 is the only version Slack has
        if (!signature.startsWith(VERSION_PREFIX)) return Result.MALFORMED
        val expected = sign(timestamp, body)
        return if (MessageDigest.isEqual(expected.toByteArray(), signature.lowercase().toByteArray())) Result.VALID else Result.INVALID
    }

    /** The `X-Slack-Signature` Slack would send for [body] at [timestamp] (Unix seconds as sent). */
    fun sign(timestamp: String, body: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(key) }
        mac.update("v0:$timestamp:".toByteArray())
        return VERSION_PREFIX + mac.doFinal(body).toHexString()
    }

    override fun toString(): String = "SlackSignatureVerifier(maxAge=$maxAge)"

    companion object {
        const val SIGNATURE_HEADER = "X-Slack-Signature"
        const val TIMESTAMP_HEADER = "X-Slack-Request-Timestamp"
        private const val VERSION_PREFIX = "v0="
    }
}

private val log = LoggerFactory.getLogger("com.fantamomo.sow.server.http.slack.SlackSignature")

private val SlackBodyKey = AttributeKey<ByteArray>("SlackBody")

/** The raw body of a request whose Slack signature was checked. Read it here: the body can be received only once. */
val ApplicationCall.slackBody: ByteArray
    get() = attributes.getOrNull(SlackBodyKey)
        ?: error("No verified Slack body: the route is not inside slackSigned { }")

/**
 * Routes in [build] only see requests signed by Slack. Others get 401 and count against [failures]
 * (by client IP, see `failureGuard` for the block).
 *
 * Slack checks the certificate of a slash command URL with a form `ssl_check=1`. That request does
 * nothing, so it is answered 200 whether it is signed or not.
 */
fun Route.slackSigned(verifier: SlackSignatureVerifier, failures: FailureLimiter, build: Route.() -> Unit): Route {
    val route = createChild(SlackSignedSelector)
    route.install(createRouteScopedPlugin("SlackSignature") {
        onCall { call ->
            val body = call.receive<ByteArray>()
            val result = verifier.verify(
                call.request.headers[SlackSignatureVerifier.TIMESTAMP_HEADER],
                call.request.headers[SlackSignatureVerifier.SIGNATURE_HEADER],
                body,
            )
            if (result == SlackSignatureVerifier.Result.VALID) {
                call.attributes.put(SlackBodyKey, body)
                return@onCall
            }
            if (isSslCheck(call, body)) {
                call.respond(HttpStatusCode.OK)
                return@onCall
            }
            failures.recordFailure(failures.key(call))
            log.warn("Rejected Slack request to {}: signature {}", call.request.path(), result.name.lowercase())
            call.respond(HttpStatusCode.Unauthorized)
        }
    })
    route.build()
    return route
}

private fun isSslCheck(call: ApplicationCall, body: ByteArray): Boolean {
    if (body.size > 512) return false
    val type = call.request.contentType()
    if (!type.match(ContentType.Application.FormUrlEncoded)) return false
    return parseQueryString(body.decodeToString())["ssl_check"] == "1"
}

private object SlackSignedSelector : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int) =
        RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(Slack signed)"
}
