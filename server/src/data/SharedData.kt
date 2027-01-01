package com.fantamomo.sow.server.data

import kotlinx.serialization.json.Json

object SharedData {
    val json = Json {
        ignoreUnknownKeys = true
    }
}