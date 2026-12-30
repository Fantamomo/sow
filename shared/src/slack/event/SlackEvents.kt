package com.fantamomo.sow.slack.event

import com.fantamomo.sow.slack.scope.ScopeRequirement
import com.fantamomo.sow.slack.scope.SlackScope
import com.fantamomo.sow.slack.scope.SlackScopes
import com.fantamomo.sow.slack.scope.scopesToRequest

/**
 * The events this project knows. Define more anywhere with [SlackEventType] and pass them to a
 * [SlackEventDecoder]: `SlackEventDecoder(SlackEvents.all + MyEvents.all)`.
 */
object SlackEvents {

    /** Each conversation type needs its own `:history` scope (and its own `message.*` subscription). */
    private val HISTORY = SlackScopes.channels.history or SlackScopes.groups.history or
            SlackScopes.im.history or SlackScopes.mpim.history

    val Message = SlackEventType(
        "message", SlackMessageEvent.serializer(), HISTORY,
        subtypes = setOf(null, "bot_message", "thread_broadcast", "file_share", "me_message"),
    )

    val MessageChanged = SlackEventType(
        "message", SlackMessageChangedEvent.serializer(), HISTORY, subtypes = setOf("message_changed"),
    )

    val MessageDeleted = SlackEventType(
        "message", SlackMessageDeletedEvent.serializer(), HISTORY, subtypes = setOf("message_deleted"),
    )

    val AppMention = SlackEventType("app_mention", SlackAppMentionEvent.serializer(), SlackScopes.app_mentions.read)

    val ReactionAdded = SlackEventType("reaction_added", SlackReactionEvent.serializer(), SlackScopes.reactions.read)
    val ReactionRemoved = SlackEventType("reaction_removed", SlackReactionEvent.serializer(), SlackScopes.reactions.read)

    val ChannelCreated = SlackEventType("channel_created", SlackChannelCreatedEvent.serializer(), SlackScopes.channels.read)
    val ChannelRename = SlackEventType("channel_rename", SlackChannelRenameEvent.serializer(), SlackScopes.channels.read)
    val ChannelArchive = SlackEventType("channel_archive", SlackChannelChangeEvent.serializer(), SlackScopes.channels.read)
    val ChannelUnarchive = SlackEventType("channel_unarchive", SlackChannelChangeEvent.serializer(), SlackScopes.channels.read)
    val ChannelDeleted = SlackEventType("channel_deleted", SlackChannelChangeEvent.serializer(), SlackScopes.channels.read)

    val MemberJoinedChannel = SlackEventType(
        "member_joined_channel", SlackMemberChannelEvent.serializer(),
        SlackScopes.channels.read or SlackScopes.groups.read,
    )
    val MemberLeftChannel = SlackEventType(
        "member_left_channel", SlackMemberChannelEvent.serializer(),
        SlackScopes.channels.read or SlackScopes.groups.read,
    )

    val UserChange = SlackEventType("user_change", SlackUserEvent.serializer(), SlackScopes.users.read)
    val TeamJoin = SlackEventType("team_join", SlackUserEvent.serializer(), SlackScopes.users.read)

    val DndUpdatedUser = SlackEventType("dnd_updated_user", SlackDndUpdatedEvent.serializer(), SlackScopes.dnd.read)

    val EmojiChanged = SlackEventType("emoji_changed", SlackEmojiChangedEvent.serializer(), SlackScopes.emoji.read)

    val PinAdded = SlackEventType("pin_added", SlackPinEvent.serializer(), SlackScopes.pins.read)
    val PinRemoved = SlackEventType("pin_removed", SlackPinEvent.serializer(), SlackScopes.pins.read)

    val FileShared = SlackEventType("file_shared", SlackFileSharedEvent.serializer(), SlackScopes.files.read)
    val FileDeleted = SlackEventType("file_deleted", SlackFileDeletedEvent.serializer(), SlackScopes.files.read)

    val ImCreated = SlackEventType("im_created", SlackImCreatedEvent.serializer(), SlackScopes.im.read)

    val AppHomeOpened = SlackEventType("app_home_opened", SlackAppHomeOpenedEvent.serializer(), ScopeRequirement.None)

    val all: List<SlackEventType<*>> by lazy {
        listOf(
            Message, MessageChanged, MessageDeleted, AppMention,
            ReactionAdded, ReactionRemoved,
            ChannelCreated, ChannelRename, ChannelArchive, ChannelUnarchive, ChannelDeleted,
            MemberJoinedChannel, MemberLeftChannel,
            UserChange, TeamJoin, DndUpdatedUser, EmojiChanged,
            PinAdded, PinRemoved, FileShared, FileDeleted, ImCreated, AppHomeOpened,
        )
    }

    /** The scopes to request so that every one of [events] can arrive. */
    fun scopesFor(events: Iterable<SlackEventType<*>>): Set<SlackScope> = scopesToRequest(events.map { it.scopes })
}
