package com.fantamomo.sow.server.http.slack

import com.fantamomo.sow.server.data.Config
import com.fantamomo.sow.server.data.RateLimiter.Inbound
import com.fantamomo.sow.server.utils.FailureLimiter
import com.fantamomo.sow.server.utils.InboundRateLimiter
import com.fantamomo.sow.slack.event.SlackEventEnvelope
import com.fantamomo.sow.slack.event.SlackEventSource
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

interface SlackRequestHandler {
    suspend fun command(command: SlackCommand): SlackAck =
        SlackAck.ephemeral("`${command.command}` is not set up on this server.")

    suspend fun interaction(interaction: SlackInteraction): SlackAck = interaction.emptyAck

    data object NoOp : SlackRequestHandler {
        override fun toString() = this::class.java.name ?: "SlackRequestHandler.NoOp"
    }
}

/**
 * Everything the Slack routes need: the signing secret, the handlers, and the events that arrived.
 *
 * Events are acknowledged as soon as they are checked and then published on [events]. Every collector
 * gets every event; with no collector they are dropped. Slack's redeliveries (same event id) are dropped
 * here, so a collector sees each event once.
 */
class SlackReceiver(
    signingSecret: String,
    val handler: SlackRequestHandler = object : SlackRequestHandler {},
    /** Slack waits 3 seconds; this leaves time for the network. */
    val ackTimeout: Duration = 2_500.milliseconds,
    eventBuffer: Int = 1_000,
    dedupSize: Int = 20_000,
    internal val eventLimit: InboundRateLimiter? = Inbound.SLACK_EVENTS,
    internal val userLimit: InboundRateLimiter? = Inbound.SLACK_INTERACTIVITY_USER,
    internal val teamLimit: InboundRateLimiter? = Inbound.SLACK_INTERACTIVITY_TEAM,
    internal val badSignatures: FailureLimiter = Inbound.SLACK_BAD_SIGNATURE,
    clock: () -> Long = System::currentTimeMillis,
) {
    init {
        require(eventBuffer > 0) { "eventBuffer must be positive" }
        require(dedupSize > 0) { "dedupSize must be positive" }
        require(ackTimeout.isPositive()) { "ackTimeout must be positive" }
    }

    val verifier = SlackSignatureVerifier(signingSecret, clock = clock)

    private val flow = MutableSharedFlow<SlackEventEnvelope>(
        extraBufferCapacity = eventBuffer,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )

    val events: SlackEventSource = object : SlackEventSource {
        private val shared = flow.asSharedFlow()
        override fun envelopes(): Flow<SlackEventEnvelope> = shared
        override fun toString(): String = "SlackEventSource(HTTP)"
    }

    private val seen = RecentIds(dedupSize)

    enum class EventResult {
        ACCEPTED,

        /** Already received: Slack retried, or sent it twice. */
        DUPLICATE,

        /** Over [eventLimit] for the team. Dropped; a retry would only add load. */
        RATE_LIMITED,

        /** The buffer is full: Slack should send it again later. */
        OVERLOADED,
    }

    internal fun accept(envelope: SlackEventEnvelope, rateLimited: Boolean = true): EventResult {
        val id = envelope.eventId
        if (id != null && !seen.add(id)) return EventResult.DUPLICATE
        val team = envelope.teamId?.value ?: envelope.raw.string("enterprise_id") ?: "unknown"
        if (rateLimited && eventLimit != null && !eventLimit.tryAcquire(team)) return EventResult.RATE_LIMITED
        if (!flow.tryEmit(envelope)) {
            if (id != null) seen.remove(id)
            return EventResult.OVERLOADED
        }
        return EventResult.ACCEPTED
    }

    /** False if the user or the team sent too many commands and interactions. */
    internal fun allowInteraction(user: Any?, team: Any?): Boolean {
        if (user != null && userLimit != null && !userLimit.tryAcquire(user)) return false
        if (team != null && teamLimit != null && !teamLimit.tryAcquire(team)) return false
        return true
    }

    override fun toString(): String = "SlackReceiver(handler=$handler)"

    companion object {
        /** From `slack.signing-secret`; null if it is not set (e.g. when Socket Mode is used instead). */
        fun fromConfig(handler: SlackRequestHandler = object : SlackRequestHandler {}): SlackReceiver? =
            Config.Slack.signingSecret()?.let { SlackReceiver(it, handler) }
    }
}

private class RecentIds(private val max: Int) {
    private val ids = object : LinkedHashMap<String, Unit>(16, 0.75f) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > max
    }

    @Synchronized
    fun add(id: String): Boolean = ids.put(id, Unit) == null

    @Synchronized
    fun remove(id: String) {
        ids.remove(id)
    }
}
