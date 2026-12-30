package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.*
import com.fantamomo.sow.slack.model.*
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object Conversations {

    /** Seeing that a conversation exists: one `:read` scope per conversation type. */
    val READ = SlackScopes.channels.read or SlackScopes.groups.read or SlackScopes.im.read or SlackScopes.mpim.read

    /** Reading messages: one `:history` scope per conversation type. */
    val HISTORY = SlackScopes.channels.history or SlackScopes.groups.history or
            SlackScopes.im.history or SlackScopes.mpim.history

    object List : PaginatedSlackMethod<List.Params, List.Response, SlackConversation>(
        name = "conversations.list",
        tier = SlackTier.TIER_2,
        scopes = READ,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            /** Default: public channels only. */
            var types: Set<ConversationType>? by optional()
            var excludeArchived: Boolean? by optional()
            var limit: Int? by optional()
            var teamId: TeamId? by optional()
        }

        @Serializable
        class Response(
            val channels: kotlin.collections.List<SlackConversation> = emptyList()
        )

        override fun items(response: Response) = response.channels
    }

    object Info : SlackMethod<Info.Params, Info.Response>(
        name = "conversations.info",
        tier = SlackTier.TIER_3,
        scopes = READ,
        readOnly = true,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
            var includeLocale: Boolean? by optional()
            var includeNumMembers: Boolean? by optional()
        }

        @Serializable
        class Response(
            val channel: SlackConversation
        )
    }

    /** Newest messages first. */
    object History : PaginatedSlackMethod<History.Params, History.Response, SlackMessage>(
        name = "conversations.history",
        tier = SlackTier.TIER_3,
        scopes = HISTORY,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()

            /** Only messages after this. */
            var oldest: SlackTs? by optional()

            /** Only messages before this. */
            var latest: SlackTs? by optional()

            /** Include messages exactly at [oldest] / [latest]. */
            var inclusive: Boolean? by optional()
            var limit: Int? by optional()
            var includeAllMetadata: Boolean? by optional()
        }

        @Serializable
        class Response(
            val messages: kotlin.collections.List<SlackMessage> = emptyList(),
            @SerialName("has_more") val hasMore: Boolean = false,
            @SerialName("pin_count") val pinCount: Int? = null,
        )

        override fun items(response: Response) = response.messages
    }

    /** A thread: the parent first, then the replies, oldest first. */
    object Replies : PaginatedSlackMethod<Replies.Params, Replies.Response, SlackMessage>(
        name = "conversations.replies",
        tier = SlackTier.TIER_3,
        scopes = HISTORY,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()

            /** The thread's parent message. */
            var ts: SlackTs by required()
            var oldest: SlackTs? by optional()
            var latest: SlackTs? by optional()
            var inclusive: Boolean? by optional()
            var limit: Int? by optional()
        }

        @Serializable
        class Response(
            val messages: kotlin.collections.List<SlackMessage> = emptyList(),
            @SerialName("has_more") val hasMore: Boolean = false,
        )

        override fun items(response: Response) = response.messages
    }

    object Members : PaginatedSlackMethod<Members.Params, Members.Response, UserId>(
        name = "conversations.members",
        tier = SlackTier.TIER_4,
        scopes = READ,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()
            var limit: Int? by optional()
        }

        @Serializable
        class Response(val members: kotlin.collections.List<UserId> = emptyList())

        override fun items(response: Response) = response.members
    }

    /** Moves the user's read marker. Person tokens only: it acts on the user's own unread state. */
    object Mark : SlackMethod<Mark.Params, SlackOk>(
        name = "conversations.mark",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.channels.write or SlackScopes.groups.write or SlackScopes.im.write or SlackScopes.mpim.write,
        tokenTypes = TokenType.PERSON,
        params = ::Params,
        response = SlackOk.serializer(),
    ) {
        class Params : SlackParams() {
            var channel: ChannelId by required()

            /** The newest message that counts as read. */
            var ts: SlackTs by required()
        }
    }

    /** Opens (or finds) a DM or group DM. Give [Params.users], or [Params.channel] to reopen one. */
    object Open : SlackMethod<Open.Params, Open.Response>(
        name = "conversations.open",
        tier = SlackTier.TIER_3,
        scopes = SlackScopes.channels.manage or SlackScopes.groups.write or SlackScopes.im.write or SlackScopes.mpim.write,
        params = ::Params,
        response = Response.serializer(),
    ) {
        class Params : SlackParams() {
            var users: kotlin.collections.List<UserId>? by optional()
            var channel: ChannelId? by optional()
            var returnIm: Boolean? by optional()
            var preventCreation: Boolean? by optional()

            override fun validate() {
                require((users != null) != (channel != null)) { "give either users or channel" }
                users?.let { require(it.size in 1..8) { "1 to 8 users" } }
            }
        }

        @Serializable
        class Response(
            val channel: SlackConversation,
            @SerialName("already_open") val alreadyOpen: Boolean = false,
            @SerialName("no_op") val noOp: Boolean = false,
        )
    }
}
