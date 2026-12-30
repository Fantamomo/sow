package com.fantamomo.sow.slack

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The JSON settings for everything Slack sends. Slack adds fields often, so unknown ones are ignored. */
val SlackJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

/**
 * Follows a dotted [path] like `messages.matches` or `response_metadata.next_cursor`.
 * Returns null if a part is missing or not an object.
 */
fun JsonObject.at(path: String): JsonElement? {
    var current: JsonElement = this
    for (part in path.split('.')) {
        current = (current as? JsonObject)?.get(part) ?: return null
    }
    return current
}
