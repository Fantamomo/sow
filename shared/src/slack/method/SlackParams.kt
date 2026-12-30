package com.fantamomo.sow.slack.method

import com.fantamomo.sow.slack.SlackInvalidRequestException
import com.fantamomo.sow.slack.model.SlackId
import com.fantamomo.sow.slack.model.SlackTs
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Instant

@DslMarker
annotation class SlackDsl

/** A value that a parameter sends as [paramValue], e.g. `public_channel` for a conversation type. */
interface SlackParamValue {
    val paramValue: String
}

/**
 * The parameters of one method, set in the call's builder:
 *
 * ```
 * class Params : SlackParams() {
 *     var channel: ChannelId by required()
 *     var threadTs: SlackTs? by optional()        // sent as thread_ts
 *     var limit: Int? by optional("limit")        // or name it explicitly
 * }
 *
 * slack.request(Conversations.History) { channel = c; limit = 50; cache(1.minutes) }
 * ```
 *
 * Property names become snake_case parameter names unless named explicitly. A missing [required]
 * parameter fails before anything is sent. Values are encoded by type: strings, booleans, numbers,
 * typed IDs, [SlackTs], `Instant` (as a Slack timestamp), [SlackParamValue], JSON (blocks) and lists
 * of these (comma-separated). Anything else is refused rather than sent as `toString()`.
 *
 * Besides parameters, the builder sets call options: [cache], [refresh], [lowPriority], [timeout],
 * and undocumented parameters with [param].
 */
@SlackDsl
abstract class SlackParams {
    private val declared = LinkedHashMap<String, Boolean>() // name -> required
    private val values = HashMap<String, Any>()
    private val extra = LinkedHashMap<String, String>()

    /** The options set with [cache], [refresh], [lowPriority] and [timeout]. */
    val options: SlackCallOptions = SlackCallOptions()

    protected fun <T : Any> required(name: String? = null): PropertyDelegateProvider<SlackParams, ReadWriteProperty<SlackParams, T>> =
        PropertyDelegateProvider { _, property ->
            val key = declare(name ?: property.name.toSnakeCase(), required = true)
            object : ReadWriteProperty<SlackParams, T> {
                @Suppress("UNCHECKED_CAST")
                override fun getValue(thisRef: SlackParams, property: KProperty<*>): T =
                    values[key] as T? ?: throw IllegalStateException("The parameter '$key' is not set")

                override fun setValue(thisRef: SlackParams, property: KProperty<*>, value: T) {
                    values[key] = value
                }
            }
        }

    protected fun <T : Any> optional(name: String? = null): PropertyDelegateProvider<SlackParams, ReadWriteProperty<SlackParams, T?>> =
        PropertyDelegateProvider { _, property ->
            val key = declare(name ?: property.name.toSnakeCase(), required = false)
            object : ReadWriteProperty<SlackParams, T?> {
                @Suppress("UNCHECKED_CAST")
                override fun getValue(thisRef: SlackParams, property: KProperty<*>): T? = values[key] as T?

                override fun setValue(thisRef: SlackParams, property: KProperty<*>, value: T?) {
                    if (value == null) values.remove(key) else values[key] = value
                }
            }
        }

    private fun declare(name: String, required: Boolean): String {
        checkName(name)
        check(name !in declared) { "The parameter '$name' is declared twice" }
        declared[name] = required
        return name
    }

    /** Checks that depend on several parameters ("text or blocks"). Throw with `require` / `check`. */
    protected open fun validate() {}

    /**
     * Sets a parameter that has no property (undocumented, or new in Slack); null removes it. A parameter
     * that has a property must be set through it. `token` is never accepted.
     */
    fun param(name: String, value: Any?) {
        checkName(name)
        require(name !in declared) { "'$name' has a property; set it there" }
        val encoded = value?.let(SlackParamEncoding::encode)
        if (encoded == null) extra.remove(name) else extra[name] = encoded
    }

    /** Serve the answer from the cache if it is younger than [ttl]; otherwise ask Slack and store it. Read-only methods only. */
    fun cache(ttl: Duration) {
        require(ttl.isPositive()) { "The cache time must be positive" }
        options.cacheTtl = ttl
        options.refresh = false
    }

    /** Always ask Slack, then store the answer for [ttl] for later calls that use [cache]. */
    fun refresh(ttl: Duration) {
        cache(ttl)
        options.refresh = true
    }

    /** Queue behind normal calls of the same method (background syncs, prefetching). */
    fun lowPriority(low: Boolean = true) {
        options.lowPriority = low
    }

    /** Fail if Slack takes longer than [timeout] for this call. */
    fun timeout(timeout: Duration) {
        require(timeout.isPositive()) { "The timeout must be positive" }
        options.timeout = timeout
    }

    /** The parameters as Slack receives them. Throws [SlackInvalidRequestException] if one is missing or invalid. */
    internal fun encode(method: String): Map<String, String> {
        try {
            validate()
            val result = LinkedHashMap<String, String>()
            for ([name, isRequired] in declared) {
                val value = values[name]
                if (value == null) {
                    if (isRequired) throw SlackInvalidRequestException(method, "the parameter '$name' is required")
                    continue
                }
                result[name] = SlackParamEncoding.encode(value) ?: continue
            }
            result.putAll(extra)
            return result
        } catch (e: SlackInvalidRequestException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw SlackInvalidRequestException(method, e.message ?: "invalid parameters", e)
        } catch (e: IllegalStateException) {
            throw SlackInvalidRequestException(method, e.message ?: "invalid parameters", e)
        }
    }

    private companion object {
        val NAME = Regex("^[a-z][a-z0-9_.]{0,63}$")
        val RESERVED = setOf("token")

        fun checkName(name: String) {
            require(NAME.matches(name)) { "Not a valid parameter name" }
            require(name !in RESERVED) { "'$name' cannot be set as a parameter" }
        }
    }
}

/** Options of one call, set in the builder. */
class SlackCallOptions internal constructor() {
    var cacheTtl: Duration? = null
        internal set
    var refresh: Boolean = false
        internal set
    var lowPriority: Boolean = false
        internal set
    var timeout: Duration? = null
        internal set

    internal fun copy(): SlackCallOptions = SlackCallOptions().also {
        it.cacheTtl = cacheTtl
        it.refresh = refresh
        it.lowPriority = lowPriority
        it.timeout = timeout
    }

    override fun toString(): String =
        "SlackCallOptions(cacheTtl=$cacheTtl, refresh=$refresh, lowPriority=$lowPriority, timeout=$timeout)"
}

/** Parameters with no properties, for [SlackMethod.raw]: everything is set with [param]. */
class RawParams : SlackParams()

/** Turns a parameter value into the string Slack expects. Null means "leave the parameter out". */
internal object SlackParamEncoding {
    fun encode(value: Any): String? = when (value) {
        is String -> value
        is Boolean -> value.toString()
        is Int, is Long, is Short, is Byte -> value.toString()
        is SlackId -> value.value
        is SlackTs -> value.value
        is Instant -> SlackTs.of(value).value
        is SlackParamValue -> value.paramValue
        is JsonNull -> null
        is JsonPrimitive -> value.content
        is JsonElement -> value.toString() // blocks, attachments, metadata
        is Iterable<*> -> value.mapNotNull { element ->
            element?.let(::encode)?.also { require(',' !in it) { "A list element cannot contain ','" } }
        }.joinToString(",")
        is Enum<*> -> value.name.lowercase()
        else -> throw IllegalArgumentException("A Slack parameter cannot hold a ${value::class.simpleName}")
    }
}

internal fun String.toSnakeCase(): String = buildString {
    for ([index, char] in this@toSnakeCase.withIndex()) {
        if (char.isUpperCase()) {
            if (index > 0) append('_')
            append(char.lowercaseChar())
        } else {
            append(char)
        }
    }
}
