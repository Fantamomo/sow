package com.fantamomo.sow.server.http

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.module() {
    installRateLimit()
    installCallId()

    routing {
        get("/") {
            call.respondText("Hello World!")
        }
    }
}