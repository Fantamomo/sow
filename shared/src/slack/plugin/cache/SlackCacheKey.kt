package com.fantamomo.sow.slack.plugin.cache

/**
 * Identifies one answer: whose ([scope], the client's `cacheScope`, so two tokens never see each
 * other's answers), the [method] and every parameter, including the page cursor. [params] is sorted.
 * [toString] hides the parameter values.
 */
data class SlackCacheKey(
    val scope: String,
    val method: String,
    val params: Map<String, String>,
) {
    override fun toString(): String = "SlackCacheKey($method, params=${params.keys})"
}