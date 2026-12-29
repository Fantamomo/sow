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

        /**
         * Number of reverse proxies in front of the server. The client IP
         * is then read from X-Forwarded-For, skipping what these proxies added. 0 trusts no header.
         */
        val trustedProxyHops = integer("trusted-proxy-hops")
            .default(0)
            .range(0..10)
            .env("TRUSTED_PROXY_HOPS")
    }

    object RateLimit : Section("rate-limit") {
        /** Turns every inbound limit off, e.g. for load tests. Outbound limits towards Slack and Apple stay on. */
        val enabled = bool("enabled")
            .default(true)
            .env("RATE_LIMIT_ENABLED")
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