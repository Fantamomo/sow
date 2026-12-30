package com.fantamomo.sow.slack.model

/** The kinds of Slack token, by prefix. */
enum class TokenType(val prefix: String) {
    /** `xoxb-`: a bot token of an installed app */
    BOT("xoxb-"),

    /** `xoxp-`: a user token of an installed app */
    USER("xoxp-"),

    /** `xoxc-`: a browser session token, used with the `d` cookie. Has no scopes and can do what the user can. */
    CLIENT("xoxc-"),

    /** `xapp-`: an app-level token. Only for app-level methods such as `apps.connections.open` (Socket Mode). */
    APP("xapp-");

    companion object {
        /** The tokens that call the ordinary Web API methods. */
        val WEB_API: Set<TokenType> = setOf(BOT, USER, CLIENT)

        /** Tokens that act as a person rather than as an app. */
        val PERSON: Set<TokenType> = setOf(USER, CLIENT)
    }
}
