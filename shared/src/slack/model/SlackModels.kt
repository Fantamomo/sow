package com.fantamomo.sow.slack.model

import com.fantamomo.sow.slack.method.SlackParamValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.time.Instant

// The fields of Slack's objects that this project uses. Everything is optional except IDs, because Slack
// leaves fields out depending on the method, the token type and the workspace. Unknown fields are ignored

/** The four kinds of conversation, as the `types` parameter of `conversations.list` takes them. */
enum class ConversationType(override val paramValue: String) : SlackParamValue {
    PUBLIC_CHANNEL("public_channel"),
    PRIVATE_CHANNEL("private_channel"),
    IM("im"),
    MPIM("mpim"),
}

/** `auth.test` */
@Serializable
data class SlackAuth(
    val url: String,
    val team: String? = null,
    val user: String? = null,
    @SerialName("team_id") val teamId: TeamId,
    @SerialName("user_id") val userId: UserId,
    @SerialName("bot_id") val botId: BotId? = null,
    @SerialName("enterprise_id") val enterpriseId: EnterpriseId? = null,
    @SerialName("is_enterprise_install") val isEnterpriseInstall: Boolean = false,
)

@Serializable
data class SlackUser(
    val id: UserId,
    @SerialName("team_id") val teamId: TeamId? = null,
    val name: String? = null,
    @SerialName("real_name") val realName: String? = null,
    val deleted: Boolean = false,
    val color: String? = null,
    val tz: String? = null,
    @SerialName("tz_offset") val tzOffset: Int? = null,
    @SerialName("is_bot") val isBot: Boolean = false,
    @SerialName("is_app_user") val isAppUser: Boolean = false,
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("is_owner") val isOwner: Boolean = false,
    @SerialName("is_restricted") val isRestricted: Boolean = false,
    @SerialName("is_ultra_restricted") val isUltraRestricted: Boolean = false,
    val updated: Long? = null,
    val profile: SlackUserProfile = SlackUserProfile(),
) {
    /** What Slack shows: the display name, else the real name, else the user name. */
    val bestName: String
        get() = profile.displayName?.ifBlank { null }
            ?: profile.realName?.ifBlank { null }
            ?: realName?.ifBlank { null }
            ?: name
            ?: id.value
}

@Serializable
data class SlackUserProfile(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("real_name") val realName: String? = null,
    val title: String? = null,
    val email: String? = null,
    @SerialName("status_text") val statusText: String? = null,
    @SerialName("status_emoji") val statusEmoji: String? = null,
    /** Unix seconds; 0 means the status does not expire. */
    @SerialName("status_expiration") val statusExpiration: Long? = null,
    @SerialName("image_24") val image24: String? = null,
    @SerialName("image_48") val image48: String? = null,
    @SerialName("image_72") val image72: String? = null,
    @SerialName("image_192") val image192: String? = null,
    @SerialName("image_512") val image512: String? = null,
    @SerialName("bot_id") val botId: BotId? = null,
)

/** A channel, private channel, DM (`isIm`) or group DM (`isMpim`). */
@Serializable
data class SlackConversation(
    val id: ChannelId,
    val name: String? = null,
    @SerialName("is_channel") val isChannel: Boolean = false,
    @SerialName("is_group") val isGroup: Boolean = false,
    @SerialName("is_im") val isIm: Boolean = false,
    @SerialName("is_mpim") val isMpim: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("is_archived") val isArchived: Boolean = false,
    @SerialName("is_general") val isGeneral: Boolean = false,
    @SerialName("is_member") val isMember: Boolean = false,
    @SerialName("is_ext_shared") val isExtShared: Boolean = false,
    /** For DMs: the other user. */
    val user: UserId? = null,
    val created: Long? = null,
    val creator: UserId? = null,
    val topic: SlackTopic? = null,
    val purpose: SlackTopic? = null,
    @SerialName("num_members") val numMembers: Int? = null,
    /** The last message the token's user has read (`conversations.info` only). */
    @SerialName("last_read") val lastRead: SlackTs? = null,
    @SerialName("unread_count") val unreadCount: Int? = null,
    @SerialName("unread_count_display") val unreadCountDisplay: Int? = null,
)

@Serializable
data class SlackTopic(
    val value: String = "",
    val creator: UserId? = null,
    @SerialName("last_set") val lastSet: Long? = null,
)

/**
 * A message from history, replies, `chat.postMessage` or the Events API. Search results have a
 * different shape: [SlackSearchMatch].
 */
@Serializable
data class SlackMessage(
    val ts: SlackTs,
    val type: String? = null,
    val subtype: String? = null,
    /** Only in events and some answers; history leaves it out. */
    val channel: ChannelId? = null,
    val user: UserId? = null,
    @SerialName("bot_id") val botId: BotId? = null,
    @SerialName("bot_profile") val botProfile: SlackBotProfile? = null,
    /** Set by bots that post under another name. */
    val username: String? = null,
    val team: TeamId? = null,
    val text: String = "",
    @SerialName("thread_ts") val threadTs: SlackTs? = null,
    @SerialName("parent_user_id") val parentUserId: UserId? = null,
    @SerialName("reply_count") val replyCount: Int = 0,
    @SerialName("reply_users") val replyUsers: List<UserId> = emptyList(),
    @SerialName("latest_reply") val latestReply: SlackTs? = null,
    val edited: SlackEdited? = null,
    val reactions: List<SlackReaction> = emptyList(),
    val files: List<SlackFile> = emptyList(),
    /** Block Kit, kept as JSON. */
    val blocks: List<JsonObject> = emptyList(),
    val attachments: List<JsonObject> = emptyList(),
    @SerialName("client_msg_id") val clientMsgId: String? = null,
) {
    val time: Instant get() = ts.toInstant()

    /** A reply in a thread (not the thread's first message). */
    val isReply: Boolean get() = threadTs != null && threadTs != ts

    /** The first message of a thread that has replies. */
    val isThreadParent: Boolean get() = threadTs == ts && replyCount > 0
}

@Serializable
data class SlackEdited(val user: UserId? = null, val ts: SlackTs? = null)

@Serializable
data class SlackBotProfile(
    val id: BotId? = null,
    val name: String? = null,
    @SerialName("app_id") val appId: AppId? = null,
    val icons: Map<String, String> = emptyMap(),
)

@Serializable
data class SlackReaction(
    /** Without colons, may carry a skin tone: `thumbsup::skin-tone-2`. */
    val name: String,
    val count: Int = 0,
    /** Slack lists only some users when there are many; [count] is the real number. */
    val users: List<UserId> = emptyList(),
)

@Serializable
data class SlackFile(
    val id: FileId,
    val name: String? = null,
    val title: String? = null,
    val mimetype: String? = null,
    val filetype: String? = null,
    @SerialName("pretty_type") val prettyType: String? = null,
    val user: UserId? = null,
    val size: Long? = null,
    val created: Long? = null,
    /** `hosted`, `external`, `snippet`, `post`, or `tombstone` for deleted files. */
    val mode: String? = null,
    @SerialName("url_private") val urlPrivate: String? = null,
    @SerialName("url_private_download") val urlPrivateDownload: String? = null,
    val permalink: String? = null,
    @SerialName("thumb_64") val thumb64: String? = null,
    @SerialName("thumb_360") val thumb360: String? = null,
    @SerialName("thumb_480") val thumb480: String? = null,
    @SerialName("thumb_720") val thumb720: String? = null,
    @SerialName("original_w") val originalWidth: Int? = null,
    @SerialName("original_h") val originalHeight: Int? = null,
    /** Only in `reactions.get` and `reactions.list`. */
    val reactions: List<SlackReaction> = emptyList(),
)

/** One hit of `search.messages`. */
@Serializable
data class SlackSearchMatch(
    val ts: SlackTs,
    val text: String = "",
    val user: UserId? = null,
    val username: String? = null,
    val team: TeamId? = null,
    val channel: SlackSearchChannel,
    val permalink: String? = null,
)

@Serializable
data class SlackSearchChannel(
    val id: ChannelId,
    val name: String? = null,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("is_im") val isIm: Boolean = false,
    @SerialName("is_mpim") val isMpim: Boolean = false,
)

/** `paging` of page-numbered lists. */
@Serializable
data class SlackPageInfo(
    val count: Int = 0,
    val total: Int = 0,
    val page: Int = 1,
    val pages: Int = 1,
)

/** `users.getPresence`. [connectionCount] only for the token's own user. */
@Serializable
data class SlackPresence(
    /** `active` or `away`. */
    val presence: String,
    val online: Boolean? = null,
    @SerialName("auto_away") val autoAway: Boolean? = null,
    @SerialName("manual_away") val manualAway: Boolean? = null,
    @SerialName("connection_count") val connectionCount: Int? = null,
    /** Unix seconds. */
    @SerialName("last_activity") val lastActivity: Long? = null,
) {
    val isActive: Boolean get() = presence == "active"
}

/** `dnd.info` and the `dnd_status` of `dnd_updated_user`. */
@Serializable
data class SlackDndStatus(
    @SerialName("dnd_enabled") val dndEnabled: Boolean = false,
    /** Unix seconds of the scheduled quiet hours. */
    @SerialName("next_dnd_start_ts") val nextDndStart: Long? = null,
    @SerialName("next_dnd_end_ts") val nextDndEnd: Long? = null,
    /** Only for the token's own user. */
    @SerialName("snooze_enabled") val snoozeEnabled: Boolean? = null,
    @SerialName("snooze_endtime") val snoozeEndTime: Long? = null,
    @SerialName("snooze_remaining") val snoozeRemaining: Long? = null,
)

@Serializable
data class SlackTeam(
    val id: TeamId,
    val name: String? = null,
    val domain: String? = null,
    @SerialName("email_domain") val emailDomain: String? = null,
    val icon: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
    @SerialName("enterprise_id") val enterpriseId: EnterpriseId? = null,
    @SerialName("enterprise_name") val enterpriseName: String? = null,
)

@Serializable
data class SlackUserGroup(
    val id: UserGroupId,
    @SerialName("team_id") val teamId: TeamId? = null,
    val name: String? = null,
    val handle: String? = null,
    val description: String? = null,
    /** Unix seconds; 0 while the group is enabled. */
    @SerialName("date_delete") val dateDelete: Long = 0,
    val users: List<UserId> = emptyList(),
    @SerialName("user_count") val userCount: Int? = null,
)

/** One entry of `pins.list`. */
@Serializable
data class SlackPinnedItem(
    /** `message` or `file`. */
    val type: String,
    val channel: ChannelId? = null,
    val created: Long? = null,
    @SerialName("created_by") val createdBy: UserId? = null,
    val message: SlackMessage? = null,
    val file: SlackFile? = null,
)

/** A message or file with its reactions, from `reactions.get` and `reactions.list`. */
@Serializable
data class SlackReactedItem(
    /** `message` or `file`. */
    val type: String,
    /** Set for messages. */
    val channel: ChannelId? = null,
    val message: SlackMessage? = null,
    val file: SlackFile? = null,
) {
    /** The reactions of the [message] or [file]. */
    val reactions: List<SlackReaction> get() = message?.reactions ?: file?.reactions ?: emptyList()
}

/** From https://docs.slack.dev/reference/methods/apps.event.authorizations.list#response */
@Serializable
data class SlackAuthorization(
    @SerialName("user_id") val userId: UserId,
    @SerialName("team_id") val teamId: TeamId? = null,
    @SerialName("enterprise_id") val enterpriseId: EnterpriseId? = null,
    // the docs say "string"
    @SerialName("is_bot") val isBot: String? = null,
)