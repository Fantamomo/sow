package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.http.plugins.TrustedProxy
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import java.net.InetAddress

/**
 * The client's IP address: the peer of the connection, or behind trusted proxies the address
 * [TrustedProxy] took from their headers. IPv6 addresses are shortened to their /64 network.
 */
fun ApplicationCall.clientIp(): String = normalizeIp(request.origin.remoteAddress)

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
