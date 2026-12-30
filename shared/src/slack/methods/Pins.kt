package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.ChannelId
import com.fantamomo.sow.slack.model.SlackPinnedItem
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Pins {
    object List : SlackMethod<List.Params, List.Response>(
        name = "pins.list",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.pins.read,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
        }

        @Serializable
        class Response(val items: kotlin.collections.List<SlackPinnedItem> = emptyList())
    }
}