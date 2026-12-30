package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import com.fantamomo.sow.slack.method.SlackTier
import com.fantamomo.sow.slack.model.ChannelId
import com.fantamomo.sow.slack.model.SlackMessage
import com.fantamomo.sow.slack.model.SlackTs
import com.fantamomo.sow.slack.scope.ScopeRequirement
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

object Chat {

    /** Slack's limit for `text`. */
    const val MAX_TEXT_LENGTH = 40_000

    object PostMessage : SlackMethod<PostMessage.Params, PostMessage.Response>(
        name = "chat.postMessage",
        tier = SlackTier.SPECIAL,
        scopes = SlackScopes.chat.write,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()

            /** The message, or the notification fallback when [blocks] are given. */
            var text: String? by optional()

            /** Block Kit blocks. */
            var blocks: JsonArray? by optional()
            var attachments: JsonArray? by optional()

            /** Reply in this thread. */
            var threadTs: SlackTs? by optional()

            /** With [threadTs]: also show the reply in the channel. */
            var replyBroadcast: Boolean? by optional()
            var mrkdwn: Boolean? by optional()
            var unfurlLinks: Boolean? by optional()
            var unfurlMedia: Boolean? by optional()

            /** `{ "event_type": ..., "event_payload": { ... } }` */
            var metadata: JsonObject? by optional()

            /** Bot tokens with `chat:write.customize`. */
            var username: String? by optional()
            var iconEmoji: String? by optional()
            var iconUrl: String? by optional()

            override fun validate() {
                require(text != null || blocks != null || attachments != null) { "give text, blocks or attachments" }
                text?.let { require(it.length <= MAX_TEXT_LENGTH) { "text is longer than $MAX_TEXT_LENGTH characters" } }
                require(replyBroadcast != true || threadTs != null) { "replyBroadcast needs threadTs" }
            }
        }

        @Serializable
        class Response(val channel: ChannelId, val ts: SlackTs, val message: SlackMessage? = null)
    }

    object Update : SlackMethod<Update.Params, Update.Response>(
        name = "chat.update",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.chat.write,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
            var ts: SlackTs by required()
            var text: String? by optional()
            var blocks: JsonArray? by optional()
            var attachments: JsonArray? by optional()
            var metadata: JsonObject? by optional()

            override fun validate() {
                require(text != null || blocks != null || attachments != null) { "give text, blocks or attachments" }
                text?.let { require(it.length <= MAX_TEXT_LENGTH) { "text is longer than $MAX_TEXT_LENGTH characters" } }
            }
        }

        @Serializable
        class Response(
            val channel: ChannelId,
            val ts: SlackTs,
            val text: String? = null,
            val message: SlackMessage? = null
        )
    }

    object Delete : SlackMethod<Delete.Params, Delete.Response>(
        name = "chat.delete",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.chat.write,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
            var ts: SlackTs by required()
        }

        @Serializable
        class Response(
            val channel: ChannelId,
            val ts: SlackTs
        )
    }

    object GetPermalink : SlackMethod<GetPermalink.Params, GetPermalink.Response>(
        name = "chat.getPermalink",
        tier = SlackTier.SPECIAL,
        scopes = ScopeRequirement.None,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
            var messageTs: SlackTs by required()
        }

        @Serializable
        class Response(
            val channel: ChannelId,
            val permalink: String
        )
    }
}

