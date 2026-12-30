package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.*
import com.fantamomo.sow.slack.model.*
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Reactions {

    object Add : SlackMethod<Add.Params, SlackOk>(
        name = "reactions.add",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.reactions.write,
        params = ::Params,
        response = SlackOk.serializer(),
    ) {
        class Params : ReactionParams()
    }

    object Remove : SlackMethod<Remove.Params, SlackOk>(
        name = "reactions.remove",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.reactions.write,
        params = ::Params,
        response = SlackOk.serializer(),
    ) {
        class Params : ReactionParams()
    }

    /** The reactions of one message ([Reactions.Get.Params.channel] and [Reactions.Get.Params.timestamp]) or one [Reactions.Get.Params.file]. */
    object Get : SlackMethod<Get.Params, SlackReactedItem>(
        name = "reactions.get",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.reactions.read,
        readOnly = true,
        params = ::Params,
        response = SlackReactedItem.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId? by optional()
            var timestamp: SlackTs? by optional()
            var file: FileId? by optional()

            /** List every user who reacted, not only the first few. */
            var full: Boolean? by optional()

            override fun validate() {
                val message = channel != null || timestamp != null
                require(message xor (file != null)) { "give either channel and timestamp, or file" }
                require(!message || (channel != null && timestamp != null)) { "a message needs both channel and timestamp" }
            }
        }
    }

    /** The items a user reacted to, newest first. */
    object List : PaginatedSlackMethod<List.Params, List.Response, SlackReactedItem>(
        name = "reactions.list",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.reactions.read,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            /** Default: the token's user. */
            var user: UserId? by optional()

            /** List every user who reacted, not only the first few. */
            var full: Boolean? by optional()
            var limit: Int? by optional()
            var teamId: TeamId? by optional()
        }

        @Serializable
        class Response(val items: kotlin.collections.List<SlackReactedItem> = emptyList())

        override fun items(response: Response) = response.items
    }

    /** The reaction [name] (without colons, e.g. `thumbsup`) on the message [timestamp] in [channel]. */
    abstract class ReactionParams : SlackParams() {
        var channel: ChannelId by required()
        var timestamp: SlackTs by required()
        var name: String by required()

        override fun validate() {
            require(NAME.matches(name)) { "a reaction name has no colons or spaces" }
        }

        private companion object {
            val NAME = Regex("^[a-z0-9_+'\\-]+(::skin-tone-[2-6])?$")
        }
    }
}