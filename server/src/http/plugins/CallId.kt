package com.fantamomo.sow.server.http.plugins

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*

private val ID_CHARS = (('A'..'Z') + ('0'..'9')).joinToString("")

fun Application.installCallId() {
    install(CallId) {
        retrieveFromHeader("X-Knot-Request-Id")
        header(HttpHeaders.XRequestId)
        generate(12, ID_CHARS)
        verify { callId: String -> callId.length in 1..64 && callId.all { c -> c.isLetterOrDigit() || c == '-' } }
    }
}