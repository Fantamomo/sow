package com.fantamomo.sow.slack.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline
import kotlin.time.Instant

// Typed Slack IDs. They are checked when created, so a user ID can never be passed where a channel ID
// belongs, and nothing that is not an ID (a token, a URL, a name) can end up in an ID parameter.
// The error messages never repeat the rejected value: it might be something secret.

/** Every typed Slack ID. [value] is the ID as Slack writes it, e.g. `C024BE91L`. */
sealed interface SlackId {
    val value: String
}

private val ID_PATTERN = Regex("^[A-Z0-9]{2,64}$")

private fun checkId(value: String, kind: String) {
    require(ID_PATTERN.matches(value)) { "Not a Slack $kind ID (expected 2-64 characters A-Z, 0-9, got ${value.length} characters)" }
}

/** A user, `U...` or `W...` (Enterprise Grid), also `USLACKBOT`. */
@Serializable
@JvmInline
value class UserId(override val value: String) : SlackId {
    init { checkId(value, "user") }
    override fun toString(): String = value
}

/** A conversation: channel `C...`, private channel `G...` or `C...`, DM `D...`. */
@Serializable
@JvmInline
value class ChannelId(override val value: String) : SlackId {
    init { checkId(value, "channel") }
    override fun toString(): String = value
}

/** A workspace, `T...`. */
@Serializable
@JvmInline
value class TeamId(override val value: String) : SlackId {
    init { checkId(value, "team") }
    override fun toString(): String = value
}

/** An Enterprise Grid organization, `E...`. */
@Serializable
@JvmInline
value class EnterpriseId(override val value: String) : SlackId {
    init { checkId(value, "enterprise") }
    override fun toString(): String = value
}

/** A bot, `B...`. Not the bot's user (that is a [UserId]). */
@Serializable
@JvmInline
value class BotId(override val value: String) : SlackId {
    init { checkId(value, "bot") }
    override fun toString(): String = value
}

/** A Slack app, `A...`. */
@Serializable
@JvmInline
value class AppId(override val value: String) : SlackId {
    init { checkId(value, "app") }
    override fun toString(): String = value
}

/** A file, `F...`. */
@Serializable
@JvmInline
value class FileId(override val value: String) : SlackId {
    init { checkId(value, "file") }
    override fun toString(): String = value
}

/** A user group, `S...`. */
@Serializable
@JvmInline
value class UserGroupId(override val value: String) : SlackId {
    init { checkId(value, "user group") }
    override fun toString(): String = value
}

/**
 * A Slack timestamp, `1712345678.123456`. Slack uses it as the ID of a message within its conversation,
 * so it is kept as the exact string Slack sent. Ordered by time.
 */
@Serializable
@JvmInline
value class SlackTs(val value: String) : Comparable<SlackTs> {
    init {
        require(TS_PATTERN.matches(value)) { "Not a Slack timestamp (expected seconds.micros)" }
    }

    val epochSeconds: Long get() = value.substringBefore('.').toLong()

    /** The part after the dot, as microseconds. */
    val micros: Long get() = value.substringAfter('.', "0").padEnd(6, '0').take(6).toLong()

    fun toInstant(): Instant = Instant.fromEpochSeconds(epochSeconds, micros * 1_000)

    override fun compareTo(other: SlackTs): Int =
        compareValuesBy(this, other, SlackTs::epochSeconds, SlackTs::micros)

    override fun toString(): String = value

    companion object {
        private val TS_PATTERN = Regex("^\\d{1,12}(\\.\\d{1,9})?$")

        /** [instant] as a Slack timestamp, e.g. for `oldest` and `latest`. */
        fun of(instant: Instant): SlackTs =
            SlackTs("${instant.epochSeconds}.${(instant.nanosecondsOfSecond / 1_000).toString().padStart(6, '0')}")
    }
}
