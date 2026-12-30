package com.fantamomo.sow.server.data

import com.fantamomo.sow.server.data.config.ConfigSpec
import com.fantamomo.sow.server.data.config.Section
import com.fantamomo.sow.server.data.config.notBlank
import com.fantamomo.sow.server.data.config.range
import com.fantamomo.sow.server.http.plugins.ProxyHeader
import com.fantamomo.sow.server.utils.IpRangeType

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
         * Reverse proxies in front of the server. By default none are trusted: forwarding headers are
         * ignored and the client is whoever opened the connection.
         */
        object Proxy : Section("proxy") {
            /**
             * How many proxies the request passes through. The client IP is the entry the outermost of
             * them added; anything before it can be written by the client and is ignored. 0 trusts no header.
             */
            val hops = integer("hops")
                .default(0)
                .range(0..10)
                .env("TRUSTED_PROXY_HOPS")

            /**
             * Addresses or CIDR ranges the nearest proxy connects from. Headers on a connection from
             * anywhere else are ignored, so a client that reaches the server directly cannot set them.
             * Empty trusts every connection, which is only safe if nothing but the proxy can reach the server.
             */
            val trustedAddresses = list("trusted-addresses", IpRangeType)
                .default(emptyList())
                .env("TRUSTED_PROXY_ADDRESSES")

            /** x-forwarded: X-Forwarded-For/-Proto/-Host. forwarded: the standard Forwarded header (RFC 7239). */
            val header = enumeration<ProxyHeader>("header")
                .default(ProxyHeader.X_FORWARDED)
                .env("TRUSTED_PROXY_HEADER")

            /** Take the scheme (http/https) from the proxy. */
            val useProto = bool("use-proto")
                .default(true)

            /**
             * Take the host name from the proxy. Off by default: many proxies pass a client's
             * X-Forwarded-Host on unchanged, so only turn it on if yours sets it.
             */
            val useHost = bool("use-host")
                .default(false)
        }
    }

    object Slack : Section("slack") {
        /**
         * The app's signing secret (Basic Information > App Credentials). Turns on the HTTP endpoints
         * under /slack; without it they are off, e.g. when the app uses Socket Mode instead.
         */
        val signingSecret = string("signing-secret")
            .notBlank()
            .env("SLACK_SIGNING_SECRET")
            .secret()
            .nullable()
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