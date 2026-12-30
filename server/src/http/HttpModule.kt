package com.fantamomo.sow.server.http

import com.fantamomo.sow.server.data.config.ConfigAccessException
import com.fantamomo.sow.server.http.plugins.installBodyLimit
import com.fantamomo.sow.server.http.plugins.installCallId
import com.fantamomo.sow.server.http.plugins.installCallLogging
import com.fantamomo.sow.server.http.plugins.installForwardedHeaders
import com.fantamomo.sow.server.http.ratelimit.installRateLimit
import com.fantamomo.sow.server.http.routes.installRoutes
import io.ktor.server.application.*

fun Application.module() {
    installForwardedHeaders()
    installRateLimit()
    installCallId()
    installCallLogging()
    installBodyLimit()

    installRoutes()
}

// reads a config value, or falls back to [default] when no config is loaded, as in tests
internal inline fun <T> configOr(default: T, read: () -> T): T =
    try {
        read()
    } catch (_: ConfigAccessException) {
        default
    }
