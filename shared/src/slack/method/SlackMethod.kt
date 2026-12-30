package com.fantamomo.sow.slack.method

import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.at
import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.scope.ScopeRequirement
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Slack's rate limit tiers ([perMinute] is Slack's documented minimum). Limits count per method, per
 * workspace and per app. [SPECIAL] methods have their own rules (e.g. `chat.postMessage`: about one
 * message per second per channel).
 *
 * @see [Slack Docs](https://docs.slack.dev/apis/web-api/rate-limits/)
 */
enum class SlackTier(val perMinute: Int?) {
    TIER_1(1),
    TIER_2(20),
    TIER_3(50),
    TIER_4(100),
    SPECIAL(null),
}

/**
 * The definition of one Web API method: its name, what it needs, its parameters [P] and its answer [R].
 * Define a method as an object:
 *
 * ```
 * object Info : SlackMethod<Info.Params, Info.Response>(
 *     name = "users.info",
 *     tier = SlackTier.TIER_4,
 *     scopes = SlackScopes.users.read,
 *     readOnly = true,
 *     params = ::Params,
 *     response = Response.serializer(),
 * ) {
 *     class Params : SlackParams() { var user: UserId by required() }
 *     @Serializable class Response(val user: SlackUser)
 * }
 * ```
 *
 * A definition holds no state and does no I/O; a `SlackClient` sends it.
 */
abstract class SlackMethod<P : SlackParams, R>(
    /** Slack's name, e.g. `conversations.history`. */
    val name: String,
    val tier: SlackTier,
    /** The scopes the token needs */
    val scopes: ScopeRequirement,
    /** The token types that may call it. Checked before sending. */
    val tokenTypes: Set<TokenType> = TokenType.WEB_API,
    /** The method changes nothing, so it may be cached and retried after a network error. */
    val readOnly: Boolean = false,
    private val params: () -> P,
    val response: KSerializer<R>,
) {
    init {
        require(NAME.matches(name)) { "Not a Slack method name: $name" }
        require(tokenTypes.isNotEmpty()) { "$name: no token type may call it" }
    }

    /**
     * A fresh, empty parameter set
     */
    fun newParams(): P = params()

    /**
     * Decodes Slack's whole answer
     *
     * Override for answers that need more than the serializer
     */
    open fun decode(json: JsonObject): R = SlackJson.decodeFromJsonElement(response, json)

    override fun toString(): String = name

    companion object {
        // dots between letter-only parts: nothing that could change the URL path
        private val NAME = Regex("^[a-zA-Z]+(\\.[a-zA-Z]+)+$")

        /**
         * A method without a definition: parameters through `param(...)`, the answer as plain JSON.
         * Give its real [scopes] and [readOnly] so the checks and the cache stay correct.
         */
        fun raw(
            name: String,
            tier: SlackTier = SlackTier.TIER_3,
            scopes: ScopeRequirement = ScopeRequirement.None,
            tokenTypes: Set<TokenType> = TokenType.WEB_API,
            readOnly: Boolean = false,
        ): SlackMethod<RawParams, JsonObject> =
            object : SlackMethod<RawParams, JsonObject>(
                name, tier, scopes, tokenTypes, readOnly, ::RawParams, JsonObject.serializer(),
            ) {
                override fun decode(json: JsonObject): JsonObject = json
            }
    }
}

/**
 * A method that returns a list over several pages. [items] takes the list out of one answer;
 * [paging] says which parameter selects the page and where the next one is announced.
 */
abstract class PaginatedSlackMethod<P : SlackParams, R, T>(
    name: String,
    tier: SlackTier,
    scopes: ScopeRequirement,
    tokenTypes: Set<TokenType> = TokenType.WEB_API,
    readOnly: Boolean = true,
    params: () -> P,
    response: KSerializer<R>,
    val paging: SlackPaging = SlackPaging.Cursor,
) : SlackMethod<P, R>(name, tier, scopes, tokenTypes, readOnly, params, response) {

    abstract fun items(response: R): List<T>
}

/** How a method pages. */
sealed class SlackPaging {
    /** The parameter that selects a page. */
    abstract val param: String

    /** The value of [param] for the page after [json], or null on the last page. */
    abstract fun next(json: JsonObject): String?

    /** `cursor`, next one in `response_metadata.next_cursor`. Most methods. */
    data object Cursor : SlackPaging() {
        override val param: String get() = "cursor"
        override fun next(json: JsonObject): String? =
            json.at("response_metadata.next_cursor")?.jsonPrimitive?.contentOrNull?.ifEmpty { null }
    }

    /** `page` numbers, with `{ page, pages }` at [pagingPath] (`messages.paging` for `search.messages`). */
    data class Numbered(val pagingPath: String = "paging") : SlackPaging() {
        override val param: String get() = "page"
        override fun next(json: JsonObject): String? {
            val paging = json.at(pagingPath) as? JsonObject ?: return null
            val page = paging["page"]?.jsonPrimitive?.intOrNull ?: return null
            val pages = paging["pages"]?.jsonPrimitive?.intOrNull ?: return null
            return if (page < pages) (page + 1).toString() else null
        }
    }
}

/** The answer of methods that report nothing but success (`reactions.add`, `conversations.mark`). */
@Serializable
data class SlackOk(val ok: Boolean = true)
