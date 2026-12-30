package com.fantamomo.sow.server.http

import io.ktor.server.application.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*

fun Application.installCallLogging() {
    install(CallLogging) {
        callIdMdc("call-id")
    }
}