package com.fantamomo.sow.slack.client

import com.fantamomo.sow.slack.*
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.engine.SlackCall
import com.fantamomo.sow.slack.engine.SlackEngine
import com.fantamomo.sow.slack.engine.SlackRawResponse
import com.fantamomo.sow.slack.method.PaginatedSlackMethod
import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.scope.SlackPermissions
import io.ktor.http.*
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Sends Slack methods through an [engine]:
 *
 * ```
 * val slack = SlackClient(DirectSlackEngine(token)) {
 *     install(SlackRetry)
 *     install(SlackCache)
 * }
 *
 * val user = slack.call(Users.Info) { user = UserId("U123") }.user           // the typed body
 * val res = slack.request(Conversations.History) { channel = c; limit = 50 }  // body + JSON + headers
 * slack.paginate(Conversations.List) { types = setOf(ConversationType.IM) }.all()   // every page
 * ```
 *
 * Before sending, every call is checked: the token type must be allowed for the method (always), the
 * known scopes must cover it ([SlackClientConfig.scopeCheck]), the parameters must be complete. The
 * scopes Slack reports in `X-OAuth-Scopes` update [permissions].
 */
class SlackClient(
    val engine: SlackEngine,
    configure: SlackClientConfig.() -> Unit = {},
) : AutoCloseable {

    private val config = SlackClientConfig().apply(configure)

    val expectOk: Boolean = config.expectOk
    val scopeCheck: ScopeCheck = config.scopeCheck

    val cacheScope: String = config.cacheScope?.also { require(it.isNotBlank()) { "cacheScope must not be blank" } }
        ?: "client-${Uuid.random()}"

    // what the token can do, as far as known
    @Volatile
    var permissions: SlackPermissions = config.permissions
        ?: if (engine.tokenType == TokenType.CLIENT) SlackPermissions.Unrestricted else SlackPermissions.Unknown
        private set

    private val chain: suspend (SlackCall) -> SlackRawResponse

    init {
        val scope = SlackPluginScope(this)
        config.installs.values.forEach { it(scope) }
        @Suppress("CanBeVal") // bug in IntelliJ
        var next: suspend (SlackCall) -> SlackRawResponse = { call -> engine.execute(call) }
        for ([_, interceptor] in scope.interceptors.sortedBy { it.first.ordinal }.asReversed()) {
            val after = next
            next = { call -> interceptor.intercept(call, after) }
        }
        chain = next
    }

    /**
     * Sends [method] and returns the whole answer.
     */
    suspend fun <P : SlackParams, R> request(method: SlackMethod<P, R>, block: P.() -> Unit = {}): SlackResponse<R> =
        execute(method, method.newParams().apply(block), emptyMap())

    /**
     * Sends [method] and returns only the typed body.
     */
    suspend fun <P : SlackParams, R> call(method: SlackMethod<P, R>, block: P.() -> Unit = {}): R =
        request(method, block).body

    /**
     * Pages through [method]. Just creates the [SlackPaginator],
     * calling [SlackPaginator.page] or any of its other methods to start sending requests.
     */
    fun <P : SlackParams, R, T> paginate(
        method: PaginatedSlackMethod<P, R, T>,
        block: P.() -> Unit = {},
    ): SlackPaginator<P, R, T> = SlackPaginator(this, method, block)

    internal suspend fun <P : SlackParams, R> execute(
        method: SlackMethod<P, R>,
        params: P,
        paging: Map<String, String>,
    ): SlackResponse<R> {
        checkAllowed(method)
        if (params.options.cacheTtl != null && !method.readOnly) {
            throw SlackInvalidRequestException(method.name, "only read-only methods can be cached")
        }
        val call = SlackCall(method, params.encode(method.name) + paging, params.options.copy())
        val raw = chain(call)
        learnScopes(raw)

        val response = SlackResponse(method, call, raw)
        if (expectOk) {
            if (raw.status == HttpStatusCode.TooManyRequests) {
                throw SlackRateLimitedException(method.name, raw.retryAfter ?: 30.seconds)
            }
            if (!response.ok) {
                throw SlackApiException(method.name, response.error ?: "unknown_error", raw.json, response.requestId)
            }
        }
        return response
    }

    private fun checkAllowed(method: SlackMethod<*, *>) {
        val type = engine.tokenType
        if (type != null && type !in method.tokenTypes) {
            throw SlackTokenTypeException(method.name, type, method.tokenTypes)
        }
        if (scopeCheck == ScopeCheck.OFF) return
        val known = permissions
        if (known.satisfies(method.scopes)) return
        when (scopeCheck) {
            ScopeCheck.STRICT -> throw SlackMissingScopeException(method.name, method.scopes, known)
            else -> config.onWarning("${method.name}: the token may lack ${method.scopes}")
        }
    }

    private fun learnScopes(raw: SlackRawResponse) {
        if (raw.fromCache || permissions is SlackPermissions.Unrestricted) return
        val header = raw.headers["X-OAuth-Scopes"] ?: return
        permissions = SlackPermissions.Granted.parseHeader(header)
    }

    /**
     * Reports a warning from a plugin.
     *
     * @see [SlackClientConfig.onWarning]
     */
    fun warn(message: String) = config.onWarning(message)

    /** Closes the engine. */
    override fun close() = engine.close()

    override fun toString(): String = "SlackClient($engine)"
}
