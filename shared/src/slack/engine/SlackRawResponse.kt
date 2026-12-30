package com.fantamomo.sow.slack.engine

import io.ktor.http.*
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class SlackRawResponse(
    val status: HttpStatusCode,
    val headers: Headers,
    val json: JsonObject,
    val fromCache: Boolean = false,
) {
    val retryAfter: Duration?
        get() = headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.seconds

    fun copy(fromCache: Boolean = this.fromCache): SlackRawResponse = SlackRawResponse(status, headers, json, fromCache)

    override fun toString(): String = "SlackRawResponse(${status.value}, fromCache=$fromCache)"
}