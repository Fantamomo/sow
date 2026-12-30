package com.fantamomo.sow.slack.event

import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.model.AppId
import com.fantamomo.sow.slack.model.TeamId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Instant

/**
 * One event as it arrived, whatever the source (Socket Mode, HTTP, a proxy): Slack's outer fields and
 * the inner [event] as JSON. Decode it with [SlackEventDecoder].
 */
class SlackEventEnvelope(
    /** Slack's unique id (`Ev...`). Slack resends an event it thinks was not received; the id stays the same. */
    val eventId: String?,
    val teamId: TeamId?,
    val apiAppId: AppId?,
    val eventTime: Instant?,
    /** The inner event: `{ "type": "message", ... }`. */
    val event: JsonObject,
    /** 0 for the first delivery, then 1, 2, 3. */
    val retryAttempt: Int = 0,
    /** Why Slack retried, e.g. `timeout`. */
    val retryReason: String? = null,
    /** The whole outer payload. */
    val raw: JsonObject,
) {
    /** The inner event's `type`, e.g. `message`, `reaction_added`. */
    val type: String? get() = event["type"]?.jsonPrimitive?.contentOrNull

    /** The inner event's `subtype`, e.g. `message_changed`. */
    val subtype: String? get() = event["subtype"]?.jsonPrimitive?.contentOrNull

    override fun toString(): String = "SlackEventEnvelope($type${subtype?.let { "/$it" } ?: ""}, id=$eventId)"

    companion object {
        /**
         * From an `event_callback` payload (the body of an Events API request, or the payload of a
         * Socket Mode `events_api` frame). Null if it is not an `event_callback` with an event.
         */
        fun fromCallback(payload: JsonObject, retryAttempt: Int = 0, retryReason: String? = null): SlackEventEnvelope? {
            val callback = SlackJson.decodeFromJsonElement(SlackEventCallback.serializer(), payload)
            if (callback.type != "event_callback") return null
            val event = callback.event ?: return null
            return SlackEventEnvelope(
                eventId = callback.eventId,
                teamId = callback.teamId,
                apiAppId = callback.apiAppId,
                eventTime = callback.eventTime?.let { Instant.fromEpochSeconds(it) },
                event = event,
                retryAttempt = retryAttempt,
                retryReason = retryReason,
                raw = payload,
            )
        }
    }
}

/** The outer body of an Events API request. */
@Serializable
class SlackEventCallback(
    /** `event_callback`, `url_verification` or `app_rate_limited`. */
    val type: String,
    @SerialName("team_id") val teamId: TeamId? = null,
    @SerialName("api_app_id") val apiAppId: AppId? = null,
    @SerialName("event_id") val eventId: String? = null,
    /** Unix seconds. */
    @SerialName("event_time") val eventTime: Long? = null,
    /** With `url_verification`: answer it to prove the URL is yours. */
    val challenge: String? = null,
    val event: JsonObject? = null,
    @SerialName("is_ext_shared_channel") val isExtSharedChannel: Boolean = false,
)

/** What an Events API request body holds. */
sealed interface SlackEventsApiBody {
    /** Slack checks the URL: answer `challenge` as plain text. */
    class UrlVerification(val challenge: String) : SlackEventsApiBody

    class Event(val envelope: SlackEventEnvelope) : SlackEventsApiBody

    /** Anything else, e.g. `app_rate_limited`. */
    class Other(val type: String, val raw: JsonObject) : SlackEventsApiBody
}

/**
 * Reads the body of an Events API request. Check Slack's request signature (`X-Slack-Signature`,
 * `X-Slack-Request-Timestamp`) before calling this: this function trusts its input.
 * [retryAttempt] and [retryReason] come from the `X-Slack-Retry-Num` / `X-Slack-Retry-Reason` headers.
 */
fun parseEventsApiBody(body: String, retryAttempt: Int = 0, retryReason: String? = null): SlackEventsApiBody {
    val json = SlackJson.parseToJsonElement(body).jsonObject
    val callback = SlackJson.decodeFromJsonElement(SlackEventCallback.serializer(), json)
    return when (callback.type) {
        "url_verification" -> SlackEventsApiBody.UrlVerification(
            requireNotNull(callback.challenge) { "url_verification without challenge" }
        )
        "event_callback" -> SlackEventEnvelope.fromCallback(json, retryAttempt, retryReason)
            ?.let { SlackEventsApiBody.Event(it) }
            ?: SlackEventsApiBody.Other(callback.type, json)
        else -> SlackEventsApiBody.Other(callback.type, json)
    }
}

/** One frame of a Socket Mode connection. */
@Serializable
class SocketModeFrame(
    /** `hello`, `events_api`, `slash_commands`, `interactive` or `disconnect`. */
    val type: String,
    @SerialName("envelope_id") val envelopeId: String? = null,
    val payload: JsonObject? = null,
    @SerialName("accepts_response_payload") val acceptsResponsePayload: Boolean = false,
    @SerialName("retry_attempt") val retryAttempt: Int = 0,
    @SerialName("retry_reason") val retryReason: String? = null,
    /** With `disconnect`: why, e.g. `refresh_requested`, `link_disabled`. */
    val reason: String? = null,
)
