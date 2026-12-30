package com.fantamomo.sow.slack.client.plugins

import com.fantamomo.sow.slack.engine.SlackCall
import com.fantamomo.sow.slack.engine.SlackRawResponse

/** Wraps the rest of the chain. */
fun interface SlackInterceptor {
    /**
     * Call [next] to continue, or answer without it.
     */
    suspend fun intercept(call: SlackCall, next: suspend (SlackCall) -> SlackRawResponse): SlackRawResponse
}