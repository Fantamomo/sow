package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.http.plugins.installBodyLimit
import com.fantamomo.sow.server.http.plugins.installCallId
import com.fantamomo.sow.server.http.plugins.installCallLogging
import com.fantamomo.sow.server.http.ratelimit.installRateLimit
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.module() {
    installRateLimit()
    installCallId()
    installCallLogging()
    installBodyLimit()

    routing {
        get("/") {
            call.respondText("Hello World!")
        }
    }
}