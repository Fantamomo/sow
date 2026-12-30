package com.fantamomo.sow.slack

import com.fantamomo.sow.slack.model.TokenType

/**
 * Marks the few places that read a raw token. The compiler refuses them without
 * `@OptIn(SensitiveSlackApi::class)`, so every place a secret leaves its wrapper is visible in review.
 */
@RequiresOptIn(
    message = "This reads a raw Slack secret. Only pass it to Slack, never log or store it.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class SensitiveSlackApi

/**
 * A Slack token. Its value never shows up in [toString], in exceptions or in logs; reading it needs
 * [SensitiveSlackApi]. Create one with [parse], which picks the type by prefix, or with a subclass.
 */
sealed class SlackToken(private val secret: String, val type: TokenType) {

    init {
        require(secret.startsWith(type.prefix)) { "A ${type.name.lowercase()} token starts with ${type.prefix}" }
        require(secret.length in 10..512 && secret.all { it.isLetterOrDigit() || it == '-' }) {
            "A Slack token holds only letters, digits and '-'"
        }
    }

    /** The raw token, to send to Slack. */
    @SensitiveSlackApi
    fun reveal(): String = secret

    class Bot(secret: String) : SlackToken(secret, TokenType.BOT)
    class User(secret: String) : SlackToken(secret, TokenType.USER)
    class App(secret: String) : SlackToken(secret, TokenType.APP)

    /** A browser session token (`xoxc-`) and its `d` cookie (`xoxd-...`, as found in the browser, URL-encoded). */
    class Client(secret: String, private val cookie: String) : SlackToken(secret, TokenType.CLIENT) {
        init {
            require(cookie.isNotEmpty() && cookie.length <= 4096 && cookie.all { it in COOKIE_CHARS }) {
                "The d cookie holds only letters, digits and - _ . % + / ="
            }
        }

        @SensitiveSlackApi
        fun revealCookie(): String = cookie

        override fun equals(other: Any?): Boolean = super.equals(other) && other is Client && other.cookie == cookie
        override fun hashCode(): Int = 31 * super.hashCode() + cookie.hashCode()
    }

    override fun equals(other: Any?): Boolean =
        other is SlackToken && other.type == type && other.secret == secret

    override fun hashCode(): Int = secret.hashCode()

    override fun toString(): String = "SlackToken.${type.name.lowercase()}(${type.prefix}...)"

    companion object {
        private val COOKIE_CHARS = buildSet {
            addAll('a'..'z')
            addAll('A'..'Z')
            addAll('0'..'9')
            addAll("-_.%+/=".toSet())
        }

        /** Picks the type by prefix. [cookie] is required for `xoxc-` tokens and refused for the others. */
        fun parse(value: String, cookie: String? = null): SlackToken {
            val type = TokenType.entries.firstOrNull { value.startsWith(it.prefix) }
                ?: throw IllegalArgumentException("Not a Slack token (unknown prefix)")
            require((type == TokenType.CLIENT) == (cookie != null)) {
                if (type == TokenType.CLIENT) "An xoxc- token needs its d cookie" else "Only xoxc- tokens take a cookie"
            }
            return when (type) {
                TokenType.BOT -> Bot(value)
                TokenType.USER -> User(value)
                TokenType.APP -> App(value)
                TokenType.CLIENT -> Client(value, cookie!!)
            }
        }
    }
}
