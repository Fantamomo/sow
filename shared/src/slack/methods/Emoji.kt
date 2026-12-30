package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Emoji {
    /** Custom emoji: name -> image URL, or `alias:other_name`. */
    object List : SlackMethod<List.Params, List.Response>(
        name = "emoji.list",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.emoji.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var includeCategories: Boolean? by optional()
        }

        @Serializable
        class Response(val emoji: Map<String, String> = emptyMap())
    }
}