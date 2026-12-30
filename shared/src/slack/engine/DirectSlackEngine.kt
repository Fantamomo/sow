package com.fantamomo.sow.slack.engine

import com.fantamomo.sow.slack.SensitiveSlackApi
import com.fantamomo.sow.slack.SlackHttpException
import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.SlackToken
import com.fantamomo.sow.slack.model.TokenType
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Sends calls straight to Slack's Web API with [token].
 *
 * Safety rules that no configuration turns off:
 * - only `https`, and only to Slack's hosts (`slack.com`, `slack-gov.com` and their subdomains) or the
 *   hosts listed in [Config.extraAllowedHosts]; the token never goes anywhere else;
 * - redirects are not followed, so the `Authorization` header cannot follow one;
 * - answers larger than [Config.maxResponseBytes] are refused;
 * - the token never appears in exceptions or `toString()`.
 *
 * Bot, user and app tokens go in the `Authorization` header; client tokens (`xoxc-`) go in the form
 * with the `d` cookie, as Slack's web client sends them.
 */
class DirectSlackEngine(
    private val token: SlackToken,
    configure: Config.() -> Unit = {},
) : SlackEngine {

    class Config {
        /** Slack's API root. Change it for GovSlack or an Enterprise Grid host. */
        var baseUrl: String = "https://slack.com/api/"

        /** More hosts the token may go to, exactly as written (no wildcards). Must still be `https`. */
        var extraAllowedHosts: Set<String> = emptySet()

        /**
         * An HTTP client to use, e.g. one with a `MockEngine` in tests. It is reconfigured to not follow
         * redirects and to not throw on error statuses. The engine never closes a client it was given.
         */
        var httpClient: HttpClient? = null

        var connectTimeout: Duration = 10.seconds
        var requestTimeout: Duration = 30.seconds

        /** Larger answers are refused. */
        var maxResponseBytes: Long = 16L * 1024 * 1024
    }

    private val settings = Config().apply(configure)
    private val baseUrl: String = checkedBaseUrl(settings.baseUrl, settings.extraAllowedHosts)
    private val maxResponseBytes = settings.maxResponseBytes.also { require(it > 0) { "maxResponseBytes must be positive" } }

    // A derived client shares the given client's engine; closing it leaves the given client usable.
    private val http: HttpClient = settings.httpClient?.config { secure() } ?: HttpClient { secure() }

    private fun HttpClientConfig<*>.secure() {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = settings.connectTimeout.inWholeMilliseconds
            requestTimeoutMillis = settings.requestTimeout.inWholeMilliseconds
        }
    }

    override val tokenType: TokenType get() = token.type

    @OptIn(SensitiveSlackApi::class)
    override suspend fun execute(call: SlackCall): SlackRawResponse {
        val method = call.method.name
        val response = try {
            http.submitForm(
                url = baseUrl + method,
                formParameters = parameters {
                    call.params.forEach { [name, value] -> if (name != "token") append(name, value) }
                    if (token is SlackToken.Client) append("token", token.reveal())
                },
            ) {
                if (token is SlackToken.Client) {
                    header(HttpHeaders.Cookie, "d=${token.revealCookie()}")
                } else {
                    bearerAuth(token.reveal())
                }
                call.options.timeout?.let { timeout { requestTimeoutMillis = it.inWholeMilliseconds } }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SlackHttpException(method, null, "no answer: ${e::class.simpleName}: ${e.message}", e)
        }
        return read(method, response)
    }

    private suspend fun read(method: String, response: HttpResponse): SlackRawResponse {
        val status = response.status
        if (status.value in 300..399) {
            throw SlackHttpException(method, status.value, "Slack answered with a redirect, which is not followed")
        }
        val length = response.contentLength()
        if (length != null && length > maxResponseBytes) {
            throw SlackHttpException(method, status.value, "the answer is too large ($length bytes)")
        }
        val bytes = try {
            response.bodyAsChannel().readBuffer(maxResponseBytes + 1).readByteArray()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SlackHttpException(method, status.value, "could not read the answer: ${e.message}", e)
        }
        if (bytes.size > maxResponseBytes) {
            throw SlackHttpException(method, status.value, "the answer is larger than $maxResponseBytes bytes")
        }
        val text = bytes.decodeToString()
        val json = try {
            SlackJson.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            null
        }

        return when {
            json != null && (status.isSuccess() || status == HttpStatusCode.TooManyRequests) ->
                SlackRawResponse(status, response.headers, json)

            // a 429 sometimes comes without a JSON body
            status == HttpStatusCode.TooManyRequests ->
                SlackRawResponse(status, response.headers, RATELIMITED)

            !status.isSuccess() ->
                throw SlackHttpException(method, status.value, "HTTP ${status.value}: ${text.take(200)}")

            else ->
                throw SlackHttpException(method, status.value, "the answer is not a JSON object: ${text.take(200)}")
        }
    }

    /** Closes the engine's HTTP client. A client given in [Config.httpClient] stays open. */
    override fun close() {
        http.close()
    }

    override fun toString(): String = "DirectSlackEngine($baseUrl, $token)"

    companion object {
        private val RATELIMITED = JsonObject(mapOf("ok" to JsonPrimitive(false), "error" to JsonPrimitive("ratelimited")))

        private val SLACK_DOMAINS = listOf("slack.com", "slack-gov.com")

        /** Is [host] one of Slack's hosts or listed in [extra]? */
        fun isAllowedHost(host: String, extra: Set<String> = emptySet()): Boolean {
            val h = host.lowercase()
            return h in extra || SLACK_DOMAINS.any { h == it || h.endsWith(".$it") }
        }

        private fun checkedBaseUrl(raw: String, extraHosts: Set<String>): String {
            val url = Url(raw)
            require(url.protocol == URLProtocol.HTTPS) { "The Slack API root must use https" }
            require(isAllowedHost(url.host, extraHosts)) { "The Slack API root must be a Slack host, not ${url.host}" }
            require(url.user == null && url.password == null) { "The Slack API root must not contain credentials" }
            require(url.encodedQuery.isEmpty() && url.fragment.isEmpty()) { "The Slack API root must not have a query or fragment" }
            return raw.substringBefore('?').removeSuffix("/") + "/"
        }
    }
}
