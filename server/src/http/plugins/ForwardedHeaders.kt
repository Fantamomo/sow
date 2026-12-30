package com.fantamomo.sow.server.http.plugins

import com.fantamomo.sow.server.data.Config
import com.fantamomo.sow.server.http.configOr
import com.fantamomo.sow.server.utils.IpRange
import com.fantamomo.sow.server.utils.parseIpLiteral
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.application.hooks.*
import io.ktor.server.plugins.*

enum class ProxyHeader { X_FORWARDED, FORWARDED }

/**
 * How far to trust the proxies in front of the server. The default trusts none.
 *
 * Every proxy appends the address it got the request from, so with [hops] proxies the entry the outermost
 * one added is the client; entries before it may be forged by the client. The scheme and host are read
 * from the same position.
 */
data class ProxyTrust(
    val hops: Int = 0,
    val trustedAddresses: List<IpRange> = emptyList(),
    val header: ProxyHeader = ProxyHeader.X_FORWARDED,
    val useProto: Boolean = true,
    val useHost: Boolean = false,
) {
    init {
        require(hops in 0..10) { "hops must be from 0 to 10" }
    }

    val enabled: Boolean get() = hops > 0

    fun describe(): String = when {
        !enabled -> "no proxy trusted, forwarding headers are ignored"
        else -> buildString {
            append("trusting $hops proxy hop(s) via ").append(if (header == ProxyHeader.FORWARDED) "Forwarded" else "X-Forwarded-*")
            append(" from ").append(if (trustedAddresses.isEmpty()) "any address" else trustedAddresses.joinToString())
            val fields = listOfNotNull("client IP", "scheme".takeIf { useProto }, "host".takeIf { useHost })
            append(" (").append(fields.joinToString()).append(')')
        }
    }

    companion object {
        val None = ProxyTrust()

        fun fromConfig() = with(Config.Server.Proxy) {
            ProxyTrust(hops(), trustedAddresses(), header(), useProto(), useHost())
        }
    }
}

class TrustedProxyConfig {
    var trust: ProxyTrust = ProxyTrust.None
}

/**
 * Rewrites [io.ktor.server.request.ApplicationRequest.origin] from the proxies' headers, as far as [ProxyTrust] allows.
 * Unlike Ktor's ForwardedHeaders plugins it reads every line of a header (proxies such as HAProxy add a
 * new line rather than appending) and can require the connection to come from a known proxy.
 */
val TrustedProxy = createApplicationPlugin("TrustedProxy", ::TrustedProxyConfig) {
    val trust = pluginConfig.trust
    on(CallSetup) { call -> trust.applyTo(call) }
}

fun Application.installForwardedHeaders(trust: ProxyTrust = configOr(ProxyTrust.None) { ProxyTrust.fromConfig() }) {
    log.info("Proxy: {}", trust.describe())
    if (trust.enabled && trust.trustedAddresses.isEmpty()) {
        log.warn("Proxy: forwarding headers are trusted from any address, make sure only the proxy can reach the server")
    }
    if (!trust.enabled) return
    install(TrustedProxy) { this.trust = trust }
}

private class Hop(val forAddress: String?, val proto: String?, val host: String?)

/** What the trusted proxies say about the original request; a null field keeps what the connection says. */
internal data class ForwardedOrigin(
    val clientAddress: String? = null,
    val scheme: URLProtocol? = null,
    val host: String? = null,
    val port: Int? = null,
)

/** Null if the headers are not to be trusted for a connection from [peer]. Invalid values are skipped. */
internal fun ProxyTrust.resolve(peer: String, headers: Headers): ForwardedOrigin? {
    if (!enabled) return null
    if (trustedAddresses.isNotEmpty() && trustedAddresses.none { peer in it }) return null

    val hop = when (header) {
        ProxyHeader.X_FORWARDED -> readXForwarded(headers)
        ProxyHeader.FORWARDED -> readForwarded(headers)
    }
    val scheme = if (!useProto) null else URLProtocol.byName[hop.proto?.trim()?.lowercase()]
        ?.takeIf { it == URLProtocol.HTTP || it == URLProtocol.HTTPS }
    val hostAndPort = if (!useHost) null else hop.host?.let(::parseHostAndPort)
    return ForwardedOrigin(
        clientAddress = hop.forAddress?.let { parseIpLiteral(it) }?.hostAddress,
        scheme = scheme,
        host = hostAndPort?.first,
        port = hostAndPort?.second ?: scheme?.defaultPort,
    )
}

private fun ProxyTrust.applyTo(call: ApplicationCall) {
    val forwarded = resolve(call.request.local.remoteAddress, call.request.headers) ?: return
    val origin = call.mutableOriginConnectionPoint
    forwarded.clientAddress?.let {
        origin.remoteAddress = it
        origin.remoteHost = it
    }
    forwarded.scheme?.let { origin.scheme = it.name }
    forwarded.host?.let { origin.serverHost = it }
    forwarded.port?.let { origin.serverPort = it }
}

/** The entry the outermost trusted proxy wrote. With fewer entries than hops, all were written by proxies. */
private fun <T> ProxyTrust.pick(values: List<T>): T? = values.getOrNull(maxOf(0, values.size - hops))

private fun ProxyTrust.readXForwarded(headers: Headers): Hop {
    fun list(name: String) = headers.getAll(name).orEmpty()
        .flatMap { it.split(',') }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    return Hop(
        forAddress = pick(list(HttpHeaders.XForwardedFor)),
        proto = if (useProto) pick(list(HttpHeaders.XForwardedProto)) else null,
        host = if (useHost) pick(list(HttpHeaders.XForwardedHost)) else null,
    )
}

private fun ProxyTrust.readForwarded(headers: Headers): Hop {
    val elements = headers.getAll(HttpHeaders.Forwarded).orEmpty().flatMap(::parseForwarded)
    val element = pick(elements) ?: return Hop(null, null, null)
    return Hop(element["for"], element["proto"], element["host"])
}

/** Splits a Forwarded header (RFC 7239) into its elements, one per proxy, honouring quoted values. */
internal fun parseForwarded(value: String): List<Map<String, String>> {
    val elements = mutableListOf<Map<String, String>>()
    var pairs = mutableMapOf<String, String>()
    val token = StringBuilder()
    var key: String? = null
    var quoted = false
    var escaped = false

    fun endPair() {
        val k = key
        if (k != null) pairs.putIfAbsent(k.trim().lowercase(), token.toString().trim())
        key = null
        token.clear()
    }

    fun endElement() {
        endPair()
        if (pairs.isNotEmpty()) elements += pairs
        pairs = mutableMapOf()
    }

    for (c in value) {
        when {
            escaped -> { token.append(c); escaped = false }
            quoted && c == '\\' -> escaped = true
            c == '"' -> quoted = !quoted
            quoted -> token.append(c)
            c == '=' && key == null -> { key = token.toString(); token.clear() }
            c == ';' -> endPair()
            c == ',' -> endElement()
            else -> token.append(c)
        }
    }
    endElement()
    return elements
}

private val HOST_CHARS = Regex("""[A-Za-z0-9.\-]+""")

private fun parseHostAndPort(value: String): Pair<String, Int?>? {
    val text = value.trim()
    val [host, portText] = when {
        text.startsWith('[') -> {
            val end = text.indexOf(']').takeIf { it > 0 } ?: return null
            val rest = text.substring(end + 1)
            if (rest.isNotEmpty() && !rest.startsWith(':')) return null
            parseIpLiteral(text.substring(0, end + 1), allowPort = false) ?: return null
            text.substring(0, end + 1) to rest.removePrefix(":").ifEmpty { null }
        }
        else -> text.substringBefore(':') to (if (':' in text) text.substringAfter(':') else null)
    }
    if (!host.startsWith('[') && !HOST_CHARS.matches(host)) return null
    val port = portText?.let { it.toIntOrNull()?.takeIf { p -> p in 1..65535 } ?: return null }
    return host to port
}
