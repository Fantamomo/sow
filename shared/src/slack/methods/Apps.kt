package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.PaginatedSlackMethod
import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.SlackAuthorization
import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Apps {
    /**
     * Socket Mode: a WebSocket URL for the next connection. App-level token (`xapp-`) only.
     *
     * @sse [Slack Docs](https://docs.slack.dev/reference/methods/apps.connections.open)
     */
    object ConnectionsOpen : SlackMethod<ConnectionsOpen.Params, ConnectionsOpen.Response>(
        name = "apps.connections.open",
        tier = SlackTier.TIER_1,
        scopes = SlackScopes.connections.write,
        tokenTypes = setOf(TokenType.APP),
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams()

        /**
         * [url] carries a one-time ticket: **do not log it**
         */
        @Serializable
        class Response(val url: String) {
            override fun toString(): String = "ConnectionsOpen.Response(url=[REDACTED])"
        }
    }

    object EventAuthorizationsList : PaginatedSlackMethod<EventAuthorizationsList.Params, EventAuthorizationsList.Response, SlackAuthorization>(
        name = "apps.event.authorizations.list",
        tier = SlackTier.SPECIAL,
        scopes = SlackScopes.authorizations.read,
        tokenTypes = setOf(TokenType.APP),
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var eventContext: String by required()
            var limit: Int? by optional()
        }

        @Serializable
        class Response(
            val authorizations: List<SlackAuthorization>,
        )

        override fun items(response: Response) = response.authorizations
    }
}