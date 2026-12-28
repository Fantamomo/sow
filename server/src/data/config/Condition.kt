package com.fantamomo.sow.server.data.config

interface ConditionContext {
    operator fun <V> get(value: ConfigValue<V>): V
}

class Condition internal constructor(
    private val describe: () -> String,
    private val predicate: (ConditionContext) -> Boolean,
) {
    val description: String get() = describe()

    internal fun test(context: ConditionContext): Boolean = predicate(context)

    infix fun and(other: Condition) = Condition({ "$description and ${other.description}" }) { test(it) && other.test(it) }

    infix fun or(other: Condition) = Condition({ "($description or ${other.description})" }) { test(it) || other.test(it) }

    operator fun not() = Condition({ "not ($description)" }) { !test(it) }

    override fun toString(): String = description

    companion object {
        fun of(description: String, predicate: ConditionContext.() -> Boolean) =
            Condition({ description }) { it.predicate() }
    }
}
