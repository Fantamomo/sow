package com.fantamomo.sow.slack.scope

/** What a token is allowed to do. */
sealed interface SlackPermissions {

    fun satisfies(requirement: ScopeRequirement): Boolean

    fun has(scope: SlackScope): Boolean = satisfies(scope)

    /** Not known yet (no answer from Slack so far). Checks pass; Slack decides. */
    data object Unknown : SlackPermissions {
        override fun satisfies(requirement: ScopeRequirement): Boolean = true
    }

    /** A client token (`xoxc-`): no scopes, can do whatever the signed-in user can. */
    data object Unrestricted : SlackPermissions {
        override fun satisfies(requirement: ScopeRequirement): Boolean = true
    }

    /**
     * The scopes a bot or user token was granted, by name. Names are kept as strings, because Slack
     * may grant scopes this project does not define.
     */
    data class Granted(val scopes: Set<String>) : SlackPermissions {
        override fun satisfies(requirement: ScopeRequirement): Boolean = requirement.isSatisfiedBy(scopes)

        companion object {
            /** From Slack's `X-OAuth-Scopes` header: `chat:write,channels:read`. */
            fun parseHeader(header: String): Granted =
                Granted(header.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet())
        }
    }
}
