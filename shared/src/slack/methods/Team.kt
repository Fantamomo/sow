package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.SlackTeam
import com.fantamomo.sow.slack.model.TeamId
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Team {
    object Info : SlackMethod<Info.Params, Info.Response>(
        name = "team.info",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.team.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var team: TeamId? by optional()
        }

        @Serializable
        class Response(val team: SlackTeam)
    }
}