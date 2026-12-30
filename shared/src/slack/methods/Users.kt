package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.PaginatedSlackMethod
import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.*
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Users {

    object Info : SlackMethod<Info.Params, Info.Response>(
        name = "users.info",
        tier = SlackTier.TIER_4,
        scopes = SlackScopes.users.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var user: UserId by required()
            var includeLocale: Boolean? by optional()
        }

        @Serializable
        class Response(val user: SlackUser)
    }

    object List : PaginatedSlackMethod<List.Params, List.Response, SlackUser>(
        name = "users.list",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.users.read,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            /** Page size, at most 200 recommended. */
            var limit: Int? by optional()
            var includeLocale: Boolean? by optional()
            /** Enterprise Grid with an org-wide token: which workspace. */
            var teamId: TeamId? by optional()
        }

        @Serializable
        class Response(val members: kotlin.collections.List<SlackUser> = emptyList())

        override fun items(response: Response) = response.members
    }

    object GetPresence : SlackMethod<GetPresence.Params, SlackPresence>(
        name = "users.getPresence",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.users.read,
        readOnly = true,
        params = ::Params,
        response = SlackPresence.serializer(),
    ) {
        class Params : SlackParams() {
            /** Leave out for the token's own user. */
            var user: UserId? by optional()
        }
    }

    object ProfileGet : SlackMethod<ProfileGet.Params, ProfileGet.Response>(
        name = "users.profile.get",
        tier = SlackTier.TIER_4,
        scopes = SlackScopes.users.profile.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            /** Leave out for the token's own user. */
            var user: UserId? by optional()
            var includeLabels: Boolean? by optional()
        }

        @Serializable
        class Response(val profile: SlackUserProfile)
    }
}
