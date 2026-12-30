package com.fantamomo.sow.slack.client.plugins

/**
 * An extension of [com.fantamomo.sow.slack.client.SlackClient] (aka a plugin):
 *
 * ```
 * SlackClient(engine) {
 *     install(SlackRetry) { maxRetries = 3 }
 * }
 * ```
 */
interface SlackPlugin<C : Any> {
    /** Each plugin can be installed once per client. */
    val key: String

    fun createConfig(): C

    fun install(config: C, scope: SlackPluginScope)
}