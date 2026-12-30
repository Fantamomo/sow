package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.data.config.ConfigAccessException
import com.fantamomo.sow.server.http.plugins.installBodyLimit
import com.fantamomo.sow.server.http.plugins.installCallId
import com.fantamomo.sow.server.http.plugins.installCallLogging
import com.fantamomo.sow.server.http.plugins.installForwardedHeaders
import com.fantamomo.sow.server.http.ratelimit.installRateLimit
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.module() {
    installForwardedHeaders()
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

/** Reads a config value, or falls back to [default] when no config is loaded, as in tests. */
internal inline fun <T> configOr(default: T, read: () -> T): T =
    try {
        read()
    } catch (_: ConfigAccessException) {
        default
    }
