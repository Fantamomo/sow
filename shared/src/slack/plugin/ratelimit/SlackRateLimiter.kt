package com.fantamomo.sow.slack.plugin.ratelimit

import com.fantamomo.sow.slack.engine.SlackCall
import kotlin.time.Duration

/**
 * Decides when a call may go out. Implement it where the limits are known: on the server, per
 * workspace and method (Slack counts per app, workspace and method), shared by every client of that
 * workspace. [com.fantamomo.sow.slack.engine.SlackCall.method] gives the method's tier, [com.fantamomo.sow.slack.engine.SlackCall.options] whether it is low priority.
 */
interface SlackRateLimiter {
    /** Runs [send] once the call may go out. */
    suspend fun <T> withPermit(call: SlackCall, send: suspend () -> T): T

    /** Slack answered 429: hold back further calls of this method for [retryAfter]. */
    fun onRateLimited(call: SlackCall, retryAfter: Duration) {}
}