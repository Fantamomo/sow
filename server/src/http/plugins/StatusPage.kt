package com.fantamomo.sow.server.http.plugins

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

fun Application.installStatusPage() {
    install(StatusPages) {
        // TODO: add more specific error handling
        // TODO: return JSON errors for api methods and nice web pages for non-api methods
        unhandled { call ->
            call.respondError(HttpStatusCode.NotFound, "method_not_found")
        }
    }
}

suspend fun ApplicationCall.respondError(
    status: HttpStatusCode,
    error: String
) {
    respond(
        status = status, buildJsonObject {
            put("ok", false)
            put("error", error)
        }
    )
}