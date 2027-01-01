package com.fantamomo.sow.server.http.routes

import com.fantamomo.sow.server.http.plugins.plainErrorResponses
import com.fantamomo.sow.server.http.ratelimit.RateLimitEnabledKey
import com.fantamomo.sow.server.http.ratelimit.failureGuard
import com.fantamomo.sow.server.http.slack.*
import com.fantamomo.sow.server.http.slack.SlackReceiver.EventResult
import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.event.SlackEventsApiBody
import com.fantamomo.sow.slack.event.parseEventsApiBody
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.fantamomo.sow.server.http.routes.Slack")

// returning a response with this header tells Slack not to send an event again; for requests that would fail the same way every time (e.g. a problem on our end)
private const val NO_RETRY_HEADER = "X-Slack-No-Retry"
// what retry number is this
private const val RETRY_NUM_HEADER = "X-Slack-Retry-Num"
// the reason for the retry, we log that
private const val RETRY_REASON_HEADER = "X-Slack-Retry-Reason"

/**
 * Slack's HTTP endpoints. Set these URLs in the app's settings:
 *
 * - Event Subscriptions > Request URL: `/slack/events`
 * - Slash Commands > Request URL (every command): `/slack/commands`
 * - Interactivity & Shortcuts > Request URL: `/slack/interactions`
 * - Interactivity & Shortcuts > Select Menus > Options Load URL: `/slack/options`
 *
 * Every request must carry a valid Slack signature (see [slackSigned]). Slack wants an answer within
 * 3 seconds; anything else than 200 counts as a failure, which Slack shows to the user (commands,
 * interactions) or answers with retries and, if it keeps failing, by switching events off.
 */
fun Route.slackRouting(receiver: SlackReceiver) {
    route("/slack") {
        // Slack reads statuses and its own headers, not our JSON error bodies
        plainErrorResponses {
            failureGuard(receiver.badSignatures) {
                slackSigned(receiver.verifier, receiver.badSignatures) {
                    post("/events") { handleEvent(call, receiver) }
                    post("/commands") { handleCommand(call, receiver) }
                    post("/interactions") { handleInteraction(call, receiver) }
                    post("/options") { handleInteraction(call, receiver) }
                }
            }
        }
    }
}

private suspend fun handleEvent(call: ApplicationCall, receiver: SlackReceiver) {
    val retryNum = call.request.headers[RETRY_NUM_HEADER]?.toIntOrNull() ?: 0
    val retryReason = call.request.headers[RETRY_REASON_HEADER]

    val body = try {
        parseEventsApiBody(call.slackBody.decodeToString(), retryNum, retryReason)
    } catch (e: Exception) {
        log.warn("Slack event body could not be read", e)
        call.response.header(NO_RETRY_HEADER, "1")
        call.respond(HttpStatusCode.BadRequest)
        return
    }

    when (body) {
        // Slack checks the URL when it is entered; we answer the challenge
        is SlackEventsApiBody.UrlVerification -> call.respondText(body.challenge, ContentType.Text.Plain)

        is SlackEventsApiBody.Event -> {
            val envelope = body.envelope
            when (receiver.accept(envelope, rateLimited = call.rateLimitsOn)) {
                EventResult.ACCEPTED -> {
                    if (retryNum > 0) log.info("Slack event {} arrived on retry {} ({})", envelope.eventId, retryNum, retryReason)
                    call.respond(HttpStatusCode.OK)
                }
                EventResult.DUPLICATE -> call.respond(HttpStatusCode.OK)
                // a 429 or an error would make Slack retry; drop it instead
                EventResult.RATE_LIMITED -> {
                    log.warn("Dropped Slack event {} ({}): team {} is over its limit", envelope.eventId, envelope.type, envelope.teamId)
                    call.respond(HttpStatusCode.OK)
                }
                EventResult.OVERLOADED -> {
                    log.warn("Slack event {} ({}) not taken: the event buffer is full, Slack will retry", envelope.eventId, envelope.type)
                    call.respond(HttpStatusCode.ServiceUnavailable)
                }
            }
        }

        is SlackEventsApiBody.Other -> {
            when (body.type) {
                // Slack stopped sending events for a minute: over 30,000 per hour for one workspace
                "app_rate_limited" -> log.warn(
                    "Slack is holding back events for team {} (minute {})",
                    body.raw.string("team_id"), body.raw["minute_rate_limited"],
                )
                else -> log.info("Ignored Slack event body of type {}", body.type)
            }
            call.respond(HttpStatusCode.OK)
        }
    }
}

private suspend fun handleCommand(call: ApplicationCall, receiver: SlackReceiver) {
    val form = parseQueryString(call.slackBody.decodeToString())
    if (form["ssl_check"] == "1") {
        call.respond(HttpStatusCode.OK)
        return
    }
    val command = SlackCommand.from(form)
    if (command == null) {
        log.warn("Slack command without command, user or team")
        call.respond(HttpStatusCode.BadRequest)
        return
    }
    if (call.rateLimitsOn && !receiver.allowInteraction(command.userId, command.teamId)) {
        call.respondAck(SlackAck.ephemeral("Too many requests, please wait a moment and try again."))
        return
    }
    val ack = answerInTime(call, receiver, "command ${command.command}", onError = { reference ->
        SlackAck.ephemeral("Something went wrong. Reference: `$reference`")
    }) { receiver.handler.command(command) }
    call.respondAck(ack)
}

private suspend fun handleInteraction(call: ApplicationCall, receiver: SlackReceiver) {
    val form = parseQueryString(call.slackBody.decodeToString())
    if (form["ssl_check"] == "1") {
        call.respond(HttpStatusCode.OK)
        return
    }
    val payload = form["payload"]?.let {
        try {
            SlackJson.parseToJsonElement(it) as? JsonObject
        } catch (_: Exception) {
            null
        }
    }
    if (payload == null) {
        log.warn("Slack interaction without a valid payload")
        call.respond(HttpStatusCode.BadRequest)
        return
    }
    val interaction = SlackInteraction.from(payload)
    val fallback = interaction.emptyAck

    // options load with every few keystrokes and closing a modal is no action: neither counts
    val counts = !interaction.isSuggestion && interaction !is SlackInteraction.ViewClosed
    if (counts && call.rateLimitsOn && !receiver.allowInteraction(interaction.userId, interaction.teamId)) {
        log.info("Slack interaction {} from {} over the limit", interaction.type, interaction.userId)
        call.respondAck(fallback)
        return
    }
    val ack = answerInTime(call, receiver, "interaction ${interaction.type}", onError = { fallback }) {
        receiver.handler.interaction(interaction)
    }
    call.respondAck(ack)
}

/** Runs [handle] within the ack timeout. On timeout the answer is [SlackAck.Empty], on an exception [onError]. */
private suspend fun answerInTime(
    call: ApplicationCall,
    receiver: SlackReceiver,
    what: String,
    onError: (reference: String) -> SlackAck,
    handle: suspend () -> SlackAck,
): SlackAck = try {
    withTimeoutOrNull(receiver.ackTimeout) { handle() } ?: run {
        log.warn("Slack {} took longer than {}, answered empty", what, receiver.ackTimeout)
        SlackAck.Empty
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    val reference = call.callId ?: "-"
    log.error("Slack {} failed", what, e)
    onError(reference)
}

private suspend fun ApplicationCall.respondAck(ack: SlackAck) = when (ack) {
    SlackAck.Empty -> respond(HttpStatusCode.OK)
    is SlackAck.Text -> respondText(ack.text, ContentType.Text.Plain)
    is SlackAck.Json -> respondText(ack.body.toString(), ContentType.Application.Json)
}

private val ApplicationCall.rateLimitsOn: Boolean
    get() = application.attributes.getOrNull(RateLimitEnabledKey) != false
