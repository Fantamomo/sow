package com.fantamomo.sow.server.data.config

import java.math.BigInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

abstract class ConfigType<T : Any>(
    val name: String,
) {
    abstract fun parse(raw: Any): T

    open fun format(value: T): String = value.toString()

    protected fun fail(message: String): Nothing = throw InvalidValueException(message)

    protected fun mismatch(raw: Any): Nothing = fail("expected $name, got ${describeRaw(raw)}")

    fun <R : Any> map(
        name: String = this.name,
        format: (R) -> String = { it.toString() },
        transform: (T) -> R,
    ): ConfigType<R> {
        val base = this
        return object : ConfigType<R>(name) {
            override fun parse(raw: Any): R = transform(base.parseSafely(raw))
            override fun format(value: R): String = format(value)
        }
    }

    override fun toString(): String = name
}

internal fun <T : Any> ConfigType<T>.parseSafely(raw: Any): T = try {
    parse(raw)
} catch (e: InvalidValueException) {
    throw e
} catch (e: IllegalArgumentException) {
    throw InvalidValueException(e.message ?: "invalid $name")
}

internal fun describeRaw(raw: Any?): String = when (raw) {
    null -> "nothing"
    is String -> "\"$raw\""
    is Map<*, *> -> "a section"
    is List<*> -> "a list"
    else -> raw.toString()
}


object StringType : ConfigType<String>("text") {
    override fun parse(raw: Any): String = when (raw) {
        is String -> raw
        is Number, is Boolean -> raw.toString() // `token: 1234` in YAML is still meant as text
        else -> mismatch(raw)
    }
}

object IntType : ConfigType<Int>("integer") {
    override fun parse(raw: Any): Int = when (raw) {
        is Int -> raw
        is Long, is BigInteger -> fail("$raw is out of range (${Int.MIN_VALUE}..${Int.MAX_VALUE})")
        is String -> raw.trim().toIntOrNull() ?: mismatch(raw)
        else -> mismatch(raw)
    }
}

object LongType : ConfigType<Long>("integer") {
    override fun parse(raw: Any): Long = when (raw) {
        is Int -> raw.toLong()
        is Long -> raw
        is BigInteger -> fail("$raw is out of range (${Long.MIN_VALUE}..${Long.MAX_VALUE})")
        is String -> raw.trim().toLongOrNull() ?: mismatch(raw)
        else -> mismatch(raw)
    }
}

object DoubleType : ConfigType<Double>("number") {
    override fun parse(raw: Any): Double = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull() ?: mismatch(raw)
        else -> mismatch(raw)
    }
}

object BooleanType : ConfigType<Boolean>("true/false") {
    override fun parse(raw: Any): Boolean = when (raw) {
        is Boolean -> raw
        is String -> when (raw.trim().lowercase()) {
            "true", "yes", "on", "1" -> true
            "false", "no", "off", "0" -> false
            else -> mismatch(raw)
        }
        else -> mismatch(raw)
    }
}

class EnumType<E : Enum<E>>(private val enumClass: Class<E>) : ConfigType<E>(
    "one of " + enumClass.enumConstants.joinToString(", ") { it.name.lowercase() }
) {
    override fun parse(raw: Any): E {
        val text = (raw as? String)?.trim()?.replace('-', '_') ?: mismatch(raw)
        return enumClass.enumConstants.firstOrNull { it.name.equals(text, ignoreCase = true) } ?: mismatch(raw)
    }

    override fun format(value: E): String = value.name.lowercase()
}

object DurationType : ConfigType<Duration>("duration") {
    override fun parse(raw: Any): Duration = when (raw) {
        is Int -> raw.seconds
        is Long -> raw.seconds
        is String -> raw.trim().let { it.toLongOrNull()?.seconds ?: Duration.parseOrNull(it) }
            ?: fail("expected a duration like \"30s\", \"5m\" or \"1h 30m\", got ${describeRaw(raw)}")
        else -> mismatch(raw)
    }
}

class ListType<E : Any>(val element: ConfigType<E>) : ConfigType<List<E>>("list of ${element.name}") {
    override fun parse(raw: Any): List<E> {
        val items: List<Any?> = when (raw) {
            is List<*> -> raw
            is String -> raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            else -> mismatch(raw)
        }
        return items.mapIndexed { index, item ->
            try {
                element.parseSafely(item ?: fail("expected ${element.name}, got nothing"))
            } catch (e: InvalidValueException) {
                throw InvalidValueException(e.message.orEmpty(), "[$index]${e.subPath}")
            }
        }
    }

    override fun format(value: List<E>): String = value.joinToString(", ", "[", "]") { element.format(it) }
}