package com.fantamomo.sow.server.data

import com.fantamomo.sow.server.App
import com.fantamomo.sow.server.http.ratelimit.RateLimitKeys
import com.fantamomo.sow.server.utils.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Every rate limit of the server in one place.
 *
 * The numbers come from how many message events Slack sends in the Hack Club Slack to one of me bots (with rate limits well above those numbers)
 */
object RateLimiter {

    /** Limits for requests that reach this server. */
    object Inbound {
        val all: List<InboundRateLimiter>
            field = mutableListOf()

        val failures: List<FailureLimiter>
            field = mutableListOf()

        /** Safety net for every request, per IP. Far above any single client, also above Slack with an unconfigured proxy. */
        val GLOBAL = rateLimit("GLOBAL", 1_200, 1.minutes, burst = 400, key = RateLimitKeys.ClientIp)

        // ---- Sign-in and pairing (no token yet, so per IP) ----

        /** Server type, sign-in methods and features. */
        val SERVER_INFO = rateLimit("SERVER_INFO", 30, 1.minutes, burst = 10, key = RateLimitKeys.ClientIp)

        /** The watch asks for a pairing code. Use together with [PAIRING_START_HOURLY]. */
        val PAIRING_START = rateLimit("PAIRING_START", 5, 1.minutes, key = RateLimitKeys.ClientIp)
        val PAIRING_START_HOURLY = rateLimit("PAIRING_START_HOURLY", 20, 1.hours, key = RateLimitKeys.ClientIp)

        /** The watch polls whether its code was confirmed, about every 2 seconds. */
        val PAIRING_POLL = rateLimit("PAIRING_POLL", 60, 1.minutes, burst = 20, key = RateLimitKeys.ClientIp)

        /** The code is entered on the server's web page. Wrong codes also count in [AUTH_FAILURES]. */
        val PAIRING_CONFIRM = rateLimit("PAIRING_CONFIRM", 5, 1.minutes, key = RateLimitKeys.ClientIp)

        /** Wrong codes, tokens or passwords: more than 10 a minute blocks the IP for 15 minutes. */
        val AUTH_FAILURES = failureLimit("AUTH_FAILURES", 10, 1.minutes, 15.minutes, RateLimitKeys.ClientIp)

        // ---- Watch API (per access token) ----

        /** Every watch API call together. Each route also has its own limit below. */
        val WATCH_API = rateLimit("WATCH_API", 300, 1.minutes, burst = 100, key = RateLimitKeys.AccessToken)

        val TOKEN_REFRESH = rateLimit("TOKEN_REFRESH", 10, 1.minutes, burst = 5, key = RateLimitKeys.AccessToken)
        val WATCH_CHANNELS = rateLimit("WATCH_CHANNELS", 30, 1.minutes, burst = 10, key = RateLimitKeys.AccessToken)

        /** History, threads and polling for new messages while the app is open (no WebSocket on watchOS). */
        val WATCH_HISTORY = rateLimit("WATCH_HISTORY", 120, 1.minutes, burst = 30, key = RateLimitKeys.AccessToken)

        /** One message by ID, used by the notification extension. Matches the relay's push rate. */
        val WATCH_MESSAGE = rateLimit("WATCH_MESSAGE", 60, 1.minutes, burst = 20, key = RateLimitKeys.AccessToken)

        val WATCH_SEND = rateLimit("WATCH_SEND", 20, 1.minutes, burst = 5, key = RateLimitKeys.AccessToken)
        val WATCH_REACTIONS = rateLimit("WATCH_REACTIONS", 30, 1.minutes, burst = 10, key = RateLimitKeys.AccessToken)
        val WATCH_MARK_READ = rateLimit("WATCH_MARK_READ", 60, 1.minutes, burst = 20, key = RateLimitKeys.AccessToken)
        val WATCH_EMOJI_SEARCH = rateLimit("WATCH_EMOJI_SEARCH", 60, 1.minutes, burst = 20, key = RateLimitKeys.AccessToken)

        /** Emoji images: only what is on screen, and cached by the watch. */
        val WATCH_EMOJI_IMAGES = rateLimit("WATCH_EMOJI_IMAGES", 300, 1.minutes, burst = 100, key = RateLimitKeys.AccessToken)

        // ---- Slack (by hand, after the signature check) ----

        /**
         * Valid events per Slack team: about 4× the busiest minute seen. Check it by hand with the team ID.
         * Over the limit, still answer 200 and drop or queue the event: a 429 or an error makes Slack
         * retry, and too many failures make Slack switch the event subscription off.
         * Slack itself stops at 30,000 events per hour per team and app (`app_rate_limited`).
         */
        val SLACK_EVENTS = rateLimit("SLACK_EVENTS", 1_200, 1.minutes, burst = 1_500)

        /** Requests with a wrong Slack signature. Slack's own requests never fail it. */
        val SLACK_BAD_SIGNATURE = failureLimit("SLACK_BAD_SIGNATURE", 10, 1.minutes, 15.minutes, RateLimitKeys.ClientIp)

        /** Slash command and buttons, by hand: per Slack user and per team. */
        val SLACK_INTERACTIVITY_USER = rateLimit("SLACK_INTERACTIVITY_USER", 10, 1.minutes, burst = 5)
        val SLACK_INTERACTIVITY_TEAM = rateLimit("SLACK_INTERACTIVITY_TEAM", 60, 1.minutes, burst = 20)

        // ---- Relay (only with the relay role on) ----

        /** Per push key, by hand: 10 at once, then one every 2 seconds (design doc). Also [RELAY_PUSH_DAILY]. */
        val RELAY_PUSH = rateLimit("RELAY_PUSH", 30, 1.minutes, burst = 10)
        val RELAY_PUSH_DAILY = rateLimit("RELAY_PUSH_DAILY", 5_000, 1.days)

        /** Per sending server. One multi-user server sends for many push keys. */
        val RELAY_PUSH_PER_IP = rateLimit("RELAY_PUSH_PER_IP", 300, 1.minutes, burst = 100, key = RateLimitKeys.ClientIp)

        /** Unknown or revoked push keys. */
        val RELAY_BAD_KEY = failureLimit("RELAY_BAD_KEY", 10, 1.minutes, 15.minutes, RateLimitKeys.ClientIp)

        /** New device registrations: per IP, per device token (by hand, reinstalls) and for the whole relay. */
        val RELAY_REGISTER_PER_IP = rateLimit("RELAY_REGISTER_PER_IP", 10, 1.hours, key = RateLimitKeys.ClientIp)
        val RELAY_REGISTER_PER_DEVICE = rateLimit("RELAY_REGISTER_PER_DEVICE", 5, 1.days)
        val RELAY_REGISTER_TOTAL = rateLimit("RELAY_REGISTER_TOTAL", 100, 1.hours, key = RateLimitKeys.Server)

        /** Sign-in without typing: the watch gets a code from the relay, the user enters it on their server. */
        val RELAY_PAIR_START = rateLimit("RELAY_PAIR_START", 5, 1.minutes, key = RateLimitKeys.ClientIp)
        val RELAY_PAIR_LOOKUP = rateLimit("RELAY_PAIR_LOOKUP", 10, 1.minutes, key = RateLimitKeys.ClientIp)

        /** Revoking a push key, by hand per key. */
        val RELAY_REVOKE = rateLimit("RELAY_REVOKE", 10, 1.minutes)

        private fun rateLimit(
            name: String,
            limit: Int,
            per: Duration,
            burst: Int = limit,
            key: RequestKey = RateLimitKeys.Server,
        ) = InboundRateLimiter(name, limit, per, burst, key).also {
            check(all.none { other -> other.name == name }) { "Duplicate rate limit $name" }
            all += it
        }

        private fun failureLimit(name: String, maxFailures: Int, window: Duration, blockFor: Duration, key: RequestKey) =
            FailureLimiter(name, maxFailures, window, blockFor, key).also { failures += it }
    }

    /**
     * Limits for calls this server makes. These wait instead of failing.
     */
    object Outbound {

        /**
         * Slack's rate limit tiers, a little below Slack's numbers. Slack counts per method, per team and per app.
         */
        enum class SlackTier(val perMinute: Int) {
            TIER_1(1),
            TIER_2(18),
            TIER_3(45),
            TIER_4(90),

            /** chat.postMessage: about 1 per second per channel; Slack answers 429 with Retry-After beyond. */
            POST_MESSAGE(60),
        }

        private val slack = ConcurrentHashMap<SlackKey, RateLimitAvoider>()

        private data class SlackKey(val teamId: String, val method: String)

        /**
         * The limiter for one Slack Web API [method] (e.g. `conversations.history` at [SlackTier.TIER_3]) in one team.
         * Run the call in `withLimit { }`. On a 429, call `backOff(retryAfter)` and retry.
         * History calls from all watches of a user share this, so serve the watch from a cache where possible.
         */
        fun slack(teamId: String, method: String, tier: SlackTier): RateLimitAvoider =
            slack.computeIfAbsent(SlackKey(teamId, method)) { RateLimitAvoider(tier.perMinute, App.scope) }

        /**
         * Pushes to Apple from the relay or from a server with its own key. Apple publishes no number;
         * this protects the account. On a 429 for one device, wait and retry that device more slowly.
         */
        val APNS = TokenBucket(capacity = 50, refillInterval = 20.milliseconds)

        fun close() {
            slack.values.forEach { it.close() }
            slack.clear()
        }
    }
}
