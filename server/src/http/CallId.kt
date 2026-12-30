package com.fantamomo.sow.server.http

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*

private val ID_CHARS = ('A'..'Z').plusElement('0'..'9')

fun Application.installCallId() {
    install(CallId) {
        retrieveFromHeader("X-Knot-Request-Id")
        header(HttpHeaders.XRequestId)
        generate(12, ID_CHARS.joinToString(""))
        verify { callId: String -> callId.length in 1..64 && callId.all { c -> c.isLetterOrDigit() || c == '-' } }
    }
}