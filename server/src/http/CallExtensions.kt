package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.data.Config
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.util.*
import java.net.InetAddress

internal val TrustedProxyHopsKey = AttributeKey<Int>("TrustedProxyHops")

/**
 * The client's IP address. Behind [Config.Server.trustedProxyHops] proxies it is read from
 * X-Forwarded-For: each proxy appends the address it got the request from, so the entry added by the
 * outermost trusted proxy is the client. Entries before it can be forged by the client and are ignored.
 * IPv6 addresses are shortened to their /64 network.
 */
fun ApplicationCall.clientIp(): String {
    val hops = application.attributes.getOrNull(TrustedProxyHopsKey) ?: 0
    val address = if (hops == 0) {
        request.local.remoteAddress
    } else {
        val chain = request.headers.getAll(HttpHeaders.XForwardedFor).orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        chain.getOrNull(chain.size - hops) ?: request.local.remoteAddress
    }
    return normalizeIp(address)
}

internal fun normalizeIp(address: String): String {
    var host = address.trim().removePrefix("[").substringBefore(']').substringBefore('%')
    // IPv4 with a port, as some proxies write it
    if (host.count { it == ':' } == 1 && '.' in host) host = host.substringBefore(':')
    if (':' !in host) return host
    // a literal with ':' is parsed, never looked up in DNS
    val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return host
    if (bytes.size != 16) return InetAddress.getByAddress(bytes).hostAddress
    bytes.fill(0, 8, 16)
    return InetAddress.getByAddress(bytes).hostAddress + "/64"
}

/** The token of an `Authorization: Bearer <token>` header, or null if there is none. */
internal fun ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substring(7)
        ?.trim()
        ?.ifEmpty { null }
