package com.fantamomo.sow.server.http.ratelimit

import com.fantamomo.sow.server.http.bearerToken
import com.fantamomo.sow.server.http.clientIp
import com.fantamomo.sow.server.utils.RequestKey
import java.security.MessageDigest

object RateLimitKeys {
    /** One bucket for the whole server. */
    val Server: RequestKey = { }

    /** One bucket per client IP, and per /64 network for IPv6, since one connection usually owns a whole /64. */
    val ClientIp: RequestKey = { call -> "ip:" + call.clientIp() }

    /**
     * One bucket per access token, so watches behind the same mobile network IP do not share a limit.
     * Requests without a token count against their IP.
     */
    val AccessToken: RequestKey = { call ->
        call.bearerToken()?.let { "token:" + sha256(it) } ?: ("ip:" + call.clientIp())
    }
}

private fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).copyOf(16).toHexString()
