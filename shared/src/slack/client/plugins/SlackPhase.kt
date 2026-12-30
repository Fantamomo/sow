package com.fantamomo.sow.slack.client.plugins

/**
 * Where an interceptor sits. A call passes the phases in this order on its way to the engine
 * (and back in reverse); within a phase, in the order the plugins were installed.
 */
enum class SlackPhase {
    /** Checks that refuse a call before anything else. */
    Validate,

    /** Answers from a cache; a hit stops here. */
    Cache,

    /** Repeats what comes after (rate limit and send) when Slack answers 429. */
    Retry,

    /** Waits for the rate limit; every retry waits again. */
    RateLimit,

    /** Right before the engine: logging, metrics, headers. */
    Send,
}