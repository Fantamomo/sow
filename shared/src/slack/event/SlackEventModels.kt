package com.fantamomo.sow.slack.event

import com.fantamomo.sow.slack.model.BotId
import com.fantamomo.sow.slack.model.ChannelId
import com.fantamomo.sow.slack.model.FileId
import com.fantamomo.sow.slack.model.SlackDndStatus
import com.fantamomo.sow.slack.model.SlackFile
import com.fantamomo.sow.slack.model.SlackMessage
import com.fantamomo.sow.slack.model.SlackTs
import com.fantamomo.sow.slack.model.SlackUser
import com.fantamomo.sow.slack.model.TeamId
import com.fantamomo.sow.slack.model.UserId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Payloads of the events in SlackEvents. Only the fields this project uses; unknown ones are ignored.

/** A new message (also `bot_message`, `thread_broadcast`, `file_share`, `me_message`). */
@Serializable
data class SlackMessageEvent(
    val channel: ChannelId,
    val ts: SlackTs,
    val subtype: String? = null,
    /** `channel`, `group`, `im` or `mpim`. */
    @SerialName("channel_type") val channelType: String? = null,
    val user: UserId? = null,
    @SerialName("bot_id") val botId: BotId? = null,
    val username: String? = null,
    val team: TeamId? = null,
    val text: String = "",
    @SerialName("thread_ts") val threadTs: SlackTs? = null,
    @SerialName("parent_user_id") val parentUserId: UserId? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
    val files: List<SlackFile> = emptyList(),
    val blocks: List<JsonObject> = emptyList(),
    val attachments: List<JsonObject> = emptyList(),
    @SerialName("client_msg_id") val clientMsgId: String? = null,
) {
    val isReply: Boolean get() = threadTs != null && threadTs != ts
}

/** A message was edited (or its unfurls changed): [message] is the new version. */
@Serializable
data class SlackMessageChangedEvent(
    val channel: ChannelId,
    val ts: SlackTs,
    @SerialName("channel_type") val channelType: String? = null,
    val hidden: Boolean = false,
    val message: SlackMessage,
    @SerialName("previous_message") val previousMessage: SlackMessage? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

/** A message was deleted: [deletedTs] is its timestamp. */
@Serializable
data class SlackMessageDeletedEvent(
    val channel: ChannelId,
    val ts: SlackTs,
    @SerialName("deleted_ts") val deletedTs: SlackTs,
    @SerialName("channel_type") val channelType: String? = null,
    val hidden: Boolean = false,
    @SerialName("previous_message") val previousMessage: SlackMessage? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

/** The bot was mentioned. */
@Serializable
data class SlackAppMentionEvent(
    val channel: ChannelId,
    val ts: SlackTs,
    val user: UserId? = null,
    val text: String = "",
    @SerialName("thread_ts") val threadTs: SlackTs? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

/** `reaction_added` and `reaction_removed`. */
@Serializable
data class SlackReactionEvent(
    val user: UserId,
    /** Without colons. */
    val reaction: String,
    /** Who wrote the item. */
    @SerialName("item_user") val itemUser: UserId? = null,
    val item: SlackReactionItem,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

@Serializable
data class SlackReactionItem(
    /** `message`, `file` or `file_comment`. */
    val type: String,
    val channel: ChannelId? = null,
    val ts: SlackTs? = null,
    val file: FileId? = null,
)

/** The channel part of `channel_created` and `channel_rename`. */
@Serializable
data class SlackEventChannel(
    val id: ChannelId,
    val name: String? = null,
    val created: Long? = null,
    val creator: UserId? = null,
)

@Serializable
data class SlackChannelCreatedEvent(val channel: SlackEventChannel)

@Serializable
data class SlackChannelRenameEvent(val channel: SlackEventChannel)

/** `channel_archive`, `channel_unarchive`, `channel_deleted`. */
@Serializable
data class SlackChannelChangeEvent(val channel: ChannelId, val user: UserId? = null)

/** `member_joined_channel` and `member_left_channel`. */
@Serializable
data class SlackMemberChannelEvent(
    val user: UserId,
    val channel: ChannelId,
    /** `C` public, `G` private. */
    @SerialName("channel_type") val channelType: String? = null,
    val team: TeamId? = null,
    /** Only when joining by invitation. */
    val inviter: UserId? = null,
)

/** `user_change` (profile, status, name) and `team_join` (a new member). */
@Serializable
data class SlackUserEvent(val user: SlackUser)

@Serializable
data class SlackDndUpdatedEvent(
    val user: UserId,
    @SerialName("dnd_status") val dndStatus: SlackDndStatus,
)

/** Custom emoji: [subtype] `add` ([name], [value]), `remove` ([names]) or `rename`. */
@Serializable
data class SlackEmojiChangedEvent(
    val subtype: String? = null,
    val name: String? = null,
    val names: List<String> = emptyList(),
    val value: String? = null,
    @SerialName("old_name") val oldName: String? = null,
    @SerialName("new_name") val newName: String? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

/** `pin_added` and `pin_removed`. [item] is the pinned message or file, as JSON. */
@Serializable
data class SlackPinEvent(
    val user: UserId? = null,
    @SerialName("channel_id") val channelId: ChannelId,
    val item: JsonObject? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

@Serializable
data class SlackFileSharedEvent(
    @SerialName("file_id") val fileId: FileId,
    @SerialName("user_id") val userId: UserId? = null,
    @SerialName("channel_id") val channelId: ChannelId? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

@Serializable
data class SlackFileDeletedEvent(
    @SerialName("file_id") val fileId: FileId,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)

/** A DM was opened with the bot or the user. */
@Serializable
data class SlackImCreatedEvent(val user: UserId, val channel: SlackEventChannel)

@Serializable
data class SlackAppHomeOpenedEvent(
    val user: UserId,
    val channel: ChannelId,
    /** `home` or `messages`. */
    val tab: String? = null,
    @SerialName("event_ts") val eventTs: SlackTs? = null,
)
