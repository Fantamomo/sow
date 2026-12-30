package com.fantamomo.sow.slack.client.plugins

import com.fantamomo.sow.slack.client.SlackClient

/** What a plugin gets while installing. */
class SlackPluginScope internal constructor(val client: SlackClient) {
    internal val interceptors = mutableListOf<Pair<SlackPhase, SlackInterceptor>>()

    fun intercept(phase: SlackPhase, interceptor: SlackInterceptor) {
        interceptors += phase to interceptor
    }
}