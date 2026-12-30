package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.PaginatedSlackMethod
import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.SlackAuth
import com.fantamomo.sow.slack.model.SlackTeam
import com.fantamomo.sow.slack.scope.ScopeRequirement
import kotlinx.serialization.Serializable

object Auth {
    /**
     * Who the token belongs to. Also the cheapest check that a token still works.
     *
     * @see [Slack Docs]()
     */
    object Test : SlackMethod<Test.Params, SlackAuth>(
        name = "auth.test",
        tier = SlackTier.SPECIAL,
        scopes = ScopeRequirement.None,
        readOnly = true,
        params = ::Params,
        response = SlackAuth.serializer(),
    ) {
        class Params : SlackParams()
    }

    object TeamsList : PaginatedSlackMethod<TeamsList.Params, TeamsList.Response, SlackTeam>(
        name = "auth.teams.list",
        tier = SlackTier.TIER_3,
        scopes = ScopeRequirement.None,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            val limit: Int? by optional()
            val includeIcon: Boolean? by optional()
        }

        @Serializable
        data class Response(
            val teams: List<SlackTeam>
        )

        override fun items(response: Response) = response.teams
    }
}