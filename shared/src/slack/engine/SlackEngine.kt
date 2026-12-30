package com.fantamomo.sow.slack.engine

import com.fantamomo.sow.slack.model.TokenType

/**
 * Carries calls to Slack. Swap it to change where calls go (straight to Slack, through your own
 * server, a fake for tests) without touching the definitions or the code that calls them.
 *
 * An engine sends exactly one HTTP request per [execute]: retries, rate limits and the cache are
 * plugins of the client. It answers every HTTP response it gets as a [SlackRawResponse], including 429
 * and `ok: false`, and throws [com.fantamomo.sow.slack.SlackHttpException] when there is no usable
 * answer.
 */
interface SlackEngine : AutoCloseable {
    /** The token type the engine sends, or null if it cannot tell (e.g. a proxy holding the token). */
    val tokenType: TokenType?

    suspend fun execute(call: SlackCall): SlackRawResponse

    override fun close() {}
}

