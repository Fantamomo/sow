package com.fantamomo.sow.slack.plugin

import com.fantamomo.sow.slack.client.plugins.SlackPhase
import com.fantamomo.sow.slack.client.plugins.SlackPlugin
import com.fantamomo.sow.slack.client.plugins.SlackPluginScope
import com.fantamomo.sow.slack.method.SlackDsl
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.TimeSource

/**
 * Logs every request that reaches the engine (each retry too): method, parameter names, status, `ok`,
 * Slack's error, the request id and the time it took. Parameter values are not logged unless listed in
 * [Config.loggedValues], because they can hold message text; tokens never are.
 */
object SlackLogging : SlackPlugin<SlackLogging.Config> {

    @SlackDsl
    class Config {
        var logger: (String) -> Unit = ::println

        /** Parameters whose values may be logged, e.g. `channel`, `limit`. */
        var loggedValues: Set<String> = setOf("channel", "limit", "cursor", "user", "types")
    }

    override val key: String = "SlackLogging"

    override fun createConfig(): Config = Config()

    override fun install(config: Config, scope: SlackPluginScope) {
        val logged = config.loggedValues - "token"
        scope.intercept(SlackPhase.Send) { call, next ->
            val params = call.params.entries.joinToString(", ") { (name, value) ->
                if (name in logged) "$name=$value" else name
            }
            val start = TimeSource.Monotonic.markNow()
            try {
                val response = next(call)
                val ok = response.json["ok"]?.jsonPrimitive?.booleanOrNull
                val error = response.json["error"]?.jsonPrimitive?.contentOrNull
                val requestId = response.headers["X-Slack-Req-Id"]
                config.logger(
                    "slack ${call.method.name}($params) -> ${response.status.value} ok=$ok" +
                            (error?.let { " error=$it" } ?: "") +
                            (requestId?.let { " req=$it" } ?: "") +
                            " in ${start.elapsedNow().inWholeMilliseconds}ms"
                )
                response
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                config.logger("slack ${call.method.name}($params) failed after ${start.elapsedNow().inWholeMilliseconds}ms: ${e.message}")
                throw e
            }
        }
    }
}
