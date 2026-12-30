package com.fantamomo.sow.slack.event

import com.fantamomo.sow.slack.SlackApiException
import com.fantamomo.sow.slack.SlackJson
import com.fantamomo.sow.slack.SlackToken
import com.fantamomo.sow.slack.client.SlackClient
import com.fantamomo.sow.slack.engine.DirectSlackEngine
import com.fantamomo.sow.slack.methods.Apps
import io.ktor.client.*
import io.ktor.client.plugins.websocket.*
import io.ktor.http.*
import io.ktor.websocket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Events over Socket Mode: the app opens a WebSocket to Slack, so it needs no public URL. Needs an
 * app-level token (`xapp-`) with `connections:write`, and Socket Mode switched on for the app.
 *
 * - Every `events_api` frame is acknowledged as soon as it arrives (Slack wants that within 3 seconds),
 *   then emitted. If your handling fails, Slack does not send the event again.
 * - Slack's redeliveries are dropped by event id (the last [Config.dedupSize] ids, across reconnects).
 * - Slack asks to reconnect now and then (`disconnect`); that and lost connections reconnect by
 *   themselves, with growing delays after failures. An invalid or revoked token ends the flow with
 *   [SlackApiException].
 * - The WebSocket URL must be `wss` on a Slack host, and it is never logged: it carries a ticket.
 *
 * `slash_commands` and `interactive` frames are not handled (and not acknowledged).
 */
class SocketModeEventSource(
    private val appToken: SlackToken.App,
    configure: Config.() -> Unit = {},
) : SlackEventSource {

    class Config {
        /** An HTTP client to use (it gets the WebSockets plugin). The source never closes a client it was given. */
        var httpClient: HttpClient? = null

        /** For GovSlack or Enterprise Grid, like [DirectSlackEngine.Config.baseUrl]. */
        var apiBaseUrl: String = "https://slack.com/api/"

        var minReconnectDelay: Duration = 1.seconds
        var maxReconnectDelay: Duration = 60.seconds

        /** How many recent event ids to remember for dropping redeliveries. */
        var dedupSize: Int = 2_000

        /** Larger frames close the connection. */
        var maxFrameBytes: Long = 4L * 1024 * 1024

        /** Called when a connection ends: Slack's reason (`refresh_requested`, ...) or the error. */
        var onDisconnect: (reason: String?, error: Throwable?) -> Unit = { _, _ -> }
    }

    private val settings = Config().apply(configure)

    init {
        require(settings.dedupSize > 0) { "dedupSize must be positive" }
        require(settings.minReconnectDelay.isPositive() && settings.maxReconnectDelay >= settings.minReconnectDelay) {
            "Reconnect delays must be positive, min <= max"
        }
    }

    override fun envelopes(): Flow<SlackEventEnvelope> = channelFlow {
        val api = SlackClient(DirectSlackEngine(appToken) {
            baseUrl = settings.apiBaseUrl
            httpClient = settings.httpClient
        })
        val ws = settings.httpClient?.config { webSockets() } ?: HttpClient { webSockets() }
        val seen = RecentIds(settings.dedupSize)
        val out: SendChannel<SlackEventEnvelope> = this
        var failures = 0
        try {
            while (isActive) {
                try {
                    val url = checkedSocketUrl(api.call(Apps.ConnectionsOpen).url)
                    val reason = session(ws, url, seen, out)
                    failures = 0
                    settings.onDisconnect(reason, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SlackApiException) {
                    if (e.isAuthError) throw e
                    failures++
                    settings.onDisconnect(null, e)
                } catch (e: Exception) {
                    failures++
                    settings.onDisconnect(null, e)
                }
                if (failures > 0) {
                    val backoff = settings.minReconnectDelay * (1 shl (failures - 1).coerceAtMost(10))
                    delay(minOf(backoff, settings.maxReconnectDelay))
                }
            }
        } finally {
            ws.close()
            api.close()
        }
    }

    private fun HttpClientConfig<*>.webSockets() {
        followRedirects = false
        install(WebSockets) {
            maxFrameSize = settings.maxFrameBytes
        }
    }

    /** One connection, until it closes. Returns Slack's disconnect reason, if it sent one. */
    private suspend fun session(ws: HttpClient, url: String, seen: RecentIds, out: SendChannel<SlackEventEnvelope>): String? {
        var reason: String? = null
        ws.webSocket(urlString = url) {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val message = try {
                    SlackJson.decodeFromString(SocketModeFrame.serializer(), frame.readText())
                } catch (e: Exception) {
                    continue // not a frame we understand
                }
                when (message.type) {
                    "hello" -> {}
                    "disconnect" -> {
                        reason = message.reason ?: "disconnect"
                        return@webSocket
                    }
                    "events_api" -> {
                        val envelopeId = message.envelopeId ?: continue
                        send(Frame.Text(buildJsonObject { put("envelope_id", JsonPrimitive(envelopeId)) }.toString()))
                        val payload = message.payload ?: continue
                        val envelope = try {
                            SlackEventEnvelope.fromCallback(payload, message.retryAttempt, message.retryReason)
                        } catch (e: Exception) {
                            null
                        } ?: continue
                        if (envelope.eventId != null && !seen.add(envelope.eventId)) continue
                        out.send(envelope)
                    }
                }
            }
        }
        return reason
    }

    override fun toString(): String = "SocketModeEventSource($appToken)"

    private companion object {
        fun checkedSocketUrl(raw: String): String {
            val url = Url(raw)
            require(url.protocol == URLProtocol.WSS) { "Slack's Socket Mode URL is not wss" }
            require(DirectSlackEngine.isAllowedHost(url.host)) { "Slack's Socket Mode URL is not on a Slack host" }
            return raw
        }
    }
}

/** The last [max] ids, to drop repeats. */
private class RecentIds(private val max: Int) {
    private val order = ArrayDeque<String>()
    private val set = HashSet<String>()

    /** False if [id] was seen recently. */
    fun add(id: String): Boolean {
        if (!set.add(id)) return false
        order.addLast(id)
        if (order.size > max) set.remove(order.removeFirst())
        return true
    }
}
