package com.fantamomo.sow.server.data

import com.fantamomo.sow.server.data.config.ConfigSpec
import com.fantamomo.sow.server.data.config.Section
import com.fantamomo.sow.server.data.config.notBlank
import com.fantamomo.sow.server.data.config.range

object Config : ConfigSpec() {

    object Server : Section("server") {
        val host = string("host")
            .default("0.0.0.0")
            .env("HOST")
        val port = integer("port")
            .default(8080)
            .range(1..65535)
            .env("PORT")
    }

    object Database : Section("database") {
        val url = string("url")
            .notBlank()
            .env("DATABASE_URL")
        val user = string("user")
            .notBlank()
            .env("DATABASE_USER")
        val password = string("password")
            .notBlank()
            .env("DATABASE_PASSWORD")
    }

}