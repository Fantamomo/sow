package com.fantamomo.sow.server.http

import com.fantamomo.sow.Greeting
import io.ktor.server.application.*
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

fun Application.module() {
    installRateLimit()

    routing {
        get("/") {
            call.respondText(Greeting.hello())
        }
    }
}