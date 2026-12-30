package com.fantamomo.sow.slack.event

import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.method.SlackDsl
import com.fantamomo.sow.slack.scope.ScopeRequirement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject

/**
 * The definition of one event: its `type`, which `subtype`s it covers, its payload [E] and the scopes
 * an app needs to receive it.
 *
 * [subtypes] null covers every subtype that no other definition claims (most events have none). A set
 * covers exactly those; put `null` in it for "no subtype". `message` needs this, because its subtypes
 * have different shapes: [SlackEvents.Message] covers new messages, [SlackEvents.MessageChanged] edits.
 */
class SlackEventType<E>(
    val type: String,
    val serializer: KSerializer<E>,
    val scopes: ScopeRequirement,
    val subtypes: Set<String?>? = null,
) {
    init {
        require(type.isNotBlank()) { "An event type is not blank" }
        require(subtypes == null || subtypes.isNotEmpty()) { "Give at least one subtype, or null for all" }
    }

    fun decode(event: JsonObject): E = SlackJson.decodeFromJsonElement(serializer, event)

    override fun toString(): String = if (subtypes == null) type else "$type$subtypes"
}

/** An event from a source, decoded as far as possible. */
sealed interface SlackIncomingEvent {
    val envelope: SlackEventEnvelope
}

/** A known event with its typed [payload]. */
class SlackEvent<E>(
    val type: SlackEventType<E>,
    val payload: E,
    override val envelope: SlackEventEnvelope,
) : SlackIncomingEvent {
    override fun toString(): String = "SlackEvent($type, id=${envelope.eventId})"
}

/** No definition covers this event. The JSON is in [envelope]. */
class UnknownSlackEvent(override val envelope: SlackEventEnvelope) : SlackIncomingEvent {
    override fun toString(): String = "UnknownSlackEvent(${envelope.type}/${envelope.subtype})"
}

/** A definition covers it, but the payload did not decode (Slack changed something, or the model is wrong). */
class UndecodableSlackEvent(
    override val envelope: SlackEventEnvelope,
    val type: SlackEventType<*>,
    val cause: Throwable,
) : SlackIncomingEvent {
    override fun toString(): String = "UndecodableSlackEvent($type: ${cause.message})"
}

/** This event as [type], or null if it is something else. */
@Suppress("UNCHECKED_CAST")
fun <E> SlackIncomingEvent.ofType(type: SlackEventType<E>): SlackEvent<E>? =
    if (this is SlackEvent<*> && this.type === type) this as SlackEvent<E> else null

/** Matches envelopes to definitions. Each (type, subtype) may be claimed by one definition only. */
class SlackEventDecoder(types: Iterable<SlackEventType<*>> = SlackEvents.all) {
    private val exact = HashMap<Pair<String, String?>, SlackEventType<*>>()
    private val anySubtype = HashMap<String, SlackEventType<*>>()

    init {
        for (definition in types) {
            val subtypes = definition.subtypes
            if (subtypes == null) {
                val previous = anySubtype.put(definition.type, definition)
                require(previous == null) { "Two definitions for every subtype of ${definition.type}" }
            } else {
                for (subtype in subtypes) {
                    val previous = exact.put(definition.type to subtype, definition)
                    require(previous == null) { "Two definitions for ${definition.type}/$subtype" }
                }
            }
        }
    }

    fun decode(envelope: SlackEventEnvelope): SlackIncomingEvent {
        val type = envelope.type ?: return UnknownSlackEvent(envelope)
        val definition = exact[type to envelope.subtype] ?: anySubtype[type] ?: return UnknownSlackEvent(envelope)
        return decodeAs(definition, envelope)
    }

    private fun <E> decodeAs(definition: SlackEventType<E>, envelope: SlackEventEnvelope): SlackIncomingEvent =
        try {
            SlackEvent(definition, definition.decode(envelope.event), envelope)
        } catch (e: Exception) {
            UndecodableSlackEvent(envelope, definition, e)
        }
}

/**
 * Where events come from: Socket Mode ([SocketModeEventSource]), an Events API endpoint, your own server.
 * The flow runs until cancelled; collecting it again starts a new connection.
 */
fun interface SlackEventSource {
    fun envelopes(): Flow<SlackEventEnvelope>
}

/** Decoded events of this source. */
fun SlackEventSource.events(decoder: SlackEventDecoder = SlackEventDecoder()): Flow<SlackIncomingEvent> =
    envelopes().map(decoder::decode)

/** Only the events of [type]. */
fun <E> Flow<SlackIncomingEvent>.filterType(type: SlackEventType<E>): Flow<SlackEvent<E>> =
    mapNotNull { it.ofType(type) }

/** Handlers per event type, for [listen]. */
@SlackDsl
class SlackEventHandlers internal constructor() {
    private val handlers = HashMap<SlackEventType<*>, MutableList<suspend (SlackEvent<*>) -> Unit>>()
    private var unknown: suspend (UnknownSlackEvent) -> Unit = {}
    private var undecodable: suspend (UndecodableSlackEvent) -> Unit = {}
    private var error: suspend (SlackIncomingEvent, Exception) -> Unit = { _, e -> throw e }

    @Suppress("UNCHECKED_CAST")
    fun <E> on(type: SlackEventType<E>, handler: suspend (SlackEvent<E>) -> Unit) {
        handlers.getOrPut(type) { mutableListOf() } += handler as suspend (SlackEvent<*>) -> Unit
    }

    fun onUnknown(handler: suspend (UnknownSlackEvent) -> Unit) {
        unknown = handler
    }

    fun onUndecodable(handler: suspend (UndecodableSlackEvent) -> Unit) {
        undecodable = handler
    }

    /** A handler threw. By default the exception ends [listen]; handle it here to keep listening. */
    fun onError(handler: suspend (SlackIncomingEvent, Exception) -> Unit) {
        error = handler
    }

    suspend fun dispatch(event: SlackIncomingEvent) {
        try {
            when (event) {
                is SlackEvent<*> -> handlers[event.type]?.forEach { it(event) }
                is UnknownSlackEvent -> unknown(event)
                is UndecodableSlackEvent -> undecodable(event)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error(event, e)
        }
    }
}

/**
 * Collects this source and calls the handlers, until cancelled:
 *
 * ```
 * source.listen {
 *     on(SlackEvents.ReactionAdded) { event -> println(event.payload.reaction) }
 *     on(SlackEvents.Message) { event -> ... }
 * }
 * ```
 */
suspend fun SlackEventSource.listen(
    decoder: SlackEventDecoder = SlackEventDecoder(),
    handlers: SlackEventHandlers.() -> Unit,
) {
    val registered = SlackEventHandlers().apply(handlers)
    events(decoder).collect { registered.dispatch(it) }
}
