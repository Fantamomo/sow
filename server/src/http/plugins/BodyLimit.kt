package com.fantamomo.sow.server.http.plugins

import io.ktor.server.application.*
import io.ktor.server.plugins.bodylimit.*

const val MAX_REQUEST_BODY_BYTES = 1L * 1024L * 1024L

fun Application.installBodyLimit() {
    install(RequestBodyLimit) {
        bodyLimit { _ ->
            MAX_REQUEST_BODY_BYTES
        }
    }
}