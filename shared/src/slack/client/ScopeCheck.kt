package com.fantamomo.sow.slack.client

// what the client should do when the known scopes do not cover a method.
enum class ScopeCheck {
    /**
     * Refuse the call with [com.fantamomo.sow.slack.SlackMissingScopeException] before sending it.
     */
    STRICT,

    /**
     * Send it anyway, and report through [SlackClientConfig.onWarning].
     */
    WARN,

    /**
     * Do not check.
     */
    OFF,
}