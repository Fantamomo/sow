package com.fantamomo.sow.slack.client

import com.fantamomo.sow.slack.client.plugins.SlackPlugin
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.method.SlackDsl
import com.fantamomo.sow.slack.scope.SlackPermissions

@SlackDsl
class SlackClientConfig internal constructor() {
    /**
     * Throw [com.fantamomo.sow.slack.SlackApiException] for `ok: false`
     * (and [com.fantamomo.sow.slack.SlackRateLimitedException] for a 429)
     */
    var expectOk: Boolean = true

    /**
     * @see ScopeCheck
     */
    var scopeCheck: ScopeCheck = ScopeCheck.STRICT

    /**
     * The scopes known up front.
     *
     * By default: unrestricted for client tokens, otherwise unknown until
     * the first answer reports them in `X-OAuth-Scopes`.
     */
    var permissions: SlackPermissions? = null

    /**
     * The key that separates this client's cached answers from everyone else's. Leave it null for a
     * random one, which shares nothing. Set it (e.g. `"T123:U456"`) only to share a cache between clients
     * of the same token; two tokens must never share one.
     */
    var cacheScope: String? = null

    /**
     * Function that takes a warning message and does something with it.
     */
    var onWarning: (String) -> Unit = {}

    internal val installs = LinkedHashMap<String, (SlackPluginScope) -> Unit>()

    fun <C : Any> install(plugin: SlackPlugin<C>, configure: C.() -> Unit = {}) {
        require(plugin.key !in installs) { "The plugin ${plugin.key} is already installed" }
        installs[plugin.key] = { scope -> plugin.install(plugin.createConfig().apply(configure), scope) }
    }
}