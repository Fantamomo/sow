package com.fantamomo.sow.slack.client

import com.fantamomo.sow.slack.SlackDecodeException
import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.at
import com.fantamomo.sow.slack.engine.SlackCall
import com.fantamomo.sow.slack.engine.SlackRawResponse
import com.fantamomo.sow.slack.method.SlackMethod
import io.ktor.http.*
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.*
import kotlinx.serialization.serializer

/**
 * One answer of [method]: the typed [body] and everything around it, the raw JSON, the HTTP status and
 * headers, Slack's warnings and the scopes Slack reported.
 */
@Suppress("UastIncorrectHttpHeaderInspection")
class SlackResponse<R> internal constructor(
    val method: SlackMethod<*, R>,
    val call: SlackCall,
    val raw: SlackRawResponse,
) {
    val status: HttpStatusCode get() = raw.status
    val headers: Headers get() = raw.headers
    val json: JsonObject get() = raw.json

    val fromCache: Boolean get() = raw.fromCache

    val ok: Boolean get() = json["ok"]?.jsonPrimitive?.booleanOrNull == true

    val error: String? get() = json["error"]?.jsonPrimitive?.contentOrNull

    val warnings: List<String>
        get() {
            val top = json["warning"]?.jsonPrimitive?.contentOrNull?.split(',').orEmpty()
            val meta = (json.at("response_metadata.warnings") as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            return (top + meta).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }

    val responseMetadata: JsonObject? get() = json["response_metadata"] as? JsonObject

    /** `X-Slack-Req-Id`, to look the request up with Slack. */
    val requestId: String? get() = headers["X-Slack-Req-Id"]

    /** `X-OAuth-Scopes`: every scope the token has. */
    val grantedScopes: Set<String>? get() = headers["X-OAuth-Scopes"]?.toScopeSet()

    /** `X-Accepted-OAuth-Scopes`: the scopes this method accepts. */
    val acceptedScopes: Set<String>? get() = headers["X-Accepted-OAuth-Scopes"]?.toScopeSet()

    /**
     * The answer decoded with the method's definition
     *
     * Lazy decoded on first access
     */
    val body: R by lazy {
        try {
            method.decode(json)
        } catch (e: Exception) {
            throw SlackDecodeException(method.name, "could not decode the answer: ${e.message}", e)
        }
    }

    /**
     * [body], or null if the answer is not [ok] or cannot be decoded.
     */
    fun bodyOrNull(): R? = if (!ok) null else runCatching { body }.getOrNull()

    /** The answer (or the part at [path], e.g. `messages.matches`) decoded as your own type. */
    fun <T> decode(serializer: KSerializer<T>, path: String? = null): T {
        val element: JsonElement = if (path == null) json else json.at(path)
            ?: throw SlackDecodeException(method.name, "the answer has no '$path'")
        return try {
            SlackJson.decodeFromJsonElement(serializer, element)
        } catch (e: Exception) {
            throw SlackDecodeException(method.name, "could not decode '${path ?: "the answer"}': ${e.message}", e)
        }
    }

    inline fun <reified T> decode(path: String? = null): T = decode(serializer<T>(), path)

    override fun toString(): String = "SlackResponse(${method.name}, ${status.value}, ok=$ok, fromCache=$fromCache)"

    private fun String.toScopeSet(): Set<String> = split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
