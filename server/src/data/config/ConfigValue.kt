package com.fantamomo.sow.server.data.config

@Suppress("UNCHECKED_CAST")
class ConfigValue<T> internal constructor(
    internal val owner: ConfigSection,
    val key: String,
    val type: ConfigType<*>,
    internal val isNullable: Boolean,
) {
    internal var default: Any? = null
    internal var hasDefault = false
    internal var conditions: List<Condition> = emptyList()
    internal var checks: List<Check> = emptyList()
    internal var envName: String? = null
    internal var isSecret = false

    @Volatile
    internal var state: Resolved = Resolved.NotLoaded

    internal class Check(val message: String, val predicate: (Any) -> Boolean)

    val path: String get() = owner.childPath(key)

    val value: T
        get() = when (val s = state) {
            is Resolved.Present -> s.value as T
            is Resolved.Inactive -> throw ConfigAccessException("Config value '$path' is not available, because ${s.reason}")
            else -> throw ConfigAccessException("Config is not loaded yet (tried to read '$path'), call load() first")
        }

    operator fun invoke(): T = value

    val valueOrNull: T?
        get() = if (isActive) value else null

    val isActive: Boolean
        get() = when (state) {
            is Resolved.Present -> true
            is Resolved.Inactive -> false
            else -> throw ConfigAccessException("Config is not loaded yet (tried to read '$path'), call load() first")
        }

    fun default(value: T): ConfigValue<T> = apply {
        default = value
        hasDefault = true
    }

    fun nullable(): ConfigValue<T?> {
        val copy = ConfigValue<T?>(owner, key, type, isNullable = true)
        copy.default = default
        copy.hasDefault = hasDefault
        copy.conditions = conditions
        copy.checks = checks
        copy.envName = envName
        copy.isSecret = isSecret
        owner.replace(this, copy)
        return copy
    }

    fun onlyIf(condition: Condition): ConfigValue<T> = apply { conditions = conditions + condition }

    fun <V> onlyIf(other: ConfigValue<V>, expected: V): ConfigValue<T> = onlyIf(other eq expected)

    fun check(message: String, predicate: (T & Any) -> Boolean): ConfigValue<T> = apply {
        checks = checks + Check(message) { predicate(it as (T & Any)) }
    }

    fun env(name: String): ConfigValue<T> = apply { envName = name }

    fun secret(): ConfigValue<T> = apply { isSecret = true }

    infix fun eq(expected: T) = Condition({ "$path = ${format(expected)}" }) { it[this] == expected }

    infix fun neq(expected: T) = Condition({ "$path != ${format(expected)}" }) { it[this] != expected }

    infix fun isIn(values: Collection<T>) =
        Condition({ "$path in ${values.joinToString(", ", "[", "]") { format(it) }}" }) { it[this] in values }

    internal fun format(value: Any?): String = when {
        isSecret -> "***"
        value == null -> "null"
        else -> (type as ConfigType<Any>).format(value)
    }

    override fun toString(): String = "ConfigValue($path: ${type.name})"
}

fun <T : Comparable<T>> ConfigValue<T>.range(range: ClosedRange<T>): ConfigValue<T> =
    check("must be in ${range.start}..${range.endInclusive}") { it in range }

fun ConfigValue<String>.notBlank(): ConfigValue<String> = check("must not be blank") { it.isNotBlank() }

fun <T> ConfigValue<List<T>>.notEmpty(): ConfigValue<List<T>> = check("must not be empty") { it.isNotEmpty() }

internal sealed interface Resolved {
    data object NotLoaded : Resolved
    data object Failed : Resolved
    class Present(val value: Any?) : Resolved
    class Inactive(val reason: String) : Resolved
}
