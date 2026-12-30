package com.fantamomo.sow.server.http.routes

import com.fantamomo.sow.server.http.configOr
import com.fantamomo.sow.server.http.slack.SlackReceiver
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.installRoutes(slack: SlackReceiver? = configOr(null) { SlackReceiver.fromConfig() }) {
    if (slack == null) log.info("Slack HTTP endpoints are off: slack.signing-secret is not set")
    routing {
        get("/") {
            call.respondText("Hello World")
        }
        if (slack != null) slackRouting(slack)
    }
}