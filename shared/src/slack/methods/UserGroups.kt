package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.SlackUserGroup
import com.fantamomo.sow.slack.model.TeamId
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object UserGroups {
    object List : SlackMethod<List.Params, List.Response>(
        name = "usergroups.list",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.usergroups.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var includeUsers: Boolean? by optional()
            var includeCount: Boolean? by optional()
            var includeDisabled: Boolean? by optional()
            var teamId: TeamId? by optional()
        }

        @Serializable
        class Response(val usergroups: kotlin.collections.List<SlackUserGroup> = emptyList())
    }
}