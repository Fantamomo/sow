package com.fantamomo.sow.server.data.config

class ConfigProblem(val path: String, val message: String, val origin: String? = null) {
    override fun toString(): String = buildString {
        append(path.ifEmpty { "<root>" }).append(": ").append(message)
        if (origin != null) append(" (from ").append(origin).append(')')
    }
}

class ConfigException(val source: String, val problems: List<ConfigProblem>) : RuntimeException(
    buildString {
        val count = if (problems.size == 1) "1 problem" else "${problems.size} problems"
        append("Invalid configuration in ").append(source).append(" (").append(count).append("):")
        problems.forEach { append("\n  - ").append(it) }
    }
)

class ConfigAccessException(message: String) : IllegalStateException(message)

class InvalidValueException(message: String, val subPath: String = "") : Exception(message)