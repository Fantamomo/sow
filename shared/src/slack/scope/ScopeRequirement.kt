package com.fantamomo.sow.slack.scope

/**
 * What a method or event needs. A single [SlackScope] is a requirement itself; combine them with
 * [and] / [or]:
 *
 * ```
 * SlackScopes.channels.history or SlackScopes.groups.history or SlackScopes.im.history
 * ```
 */
sealed interface ScopeRequirement {

    /** Whether a token with the scope names [granted] meets this requirement. */
    fun isSatisfiedBy(granted: Set<String>): Boolean

    /** Every scope this requirement mentions (for an app manifest: the scopes to request). */
    val scopes: Set<SlackScope>

    infix fun and(other: ScopeRequirement): ScopeRequirement = allOf(this, other)

    infix fun or(other: ScopeRequirement): ScopeRequirement = anyOf(this, other)

    /** Needs no scope (`auth.test`, `chat.getPermalink`). */
    data object None : ScopeRequirement {
        override fun isSatisfiedBy(granted: Set<String>): Boolean = true
        override val scopes: Set<SlackScope> get() = emptySet()
        override fun and(other: ScopeRequirement): ScopeRequirement = other
        override fun or(other: ScopeRequirement): ScopeRequirement = this
        override fun toString(): String = "no scope"
    }

    class AllOf internal constructor(val parts: List<ScopeRequirement>) : ScopeRequirement {
        override fun isSatisfiedBy(granted: Set<String>): Boolean = parts.all { it.isSatisfiedBy(granted) }
        override val scopes: Set<SlackScope> get() = parts.flatMapTo(LinkedHashSet()) { it.scopes }
        override fun equals(other: Any?): Boolean = other is AllOf && other.parts == parts
        override fun hashCode(): Int = parts.hashCode()
        override fun toString(): String = parts.joinToString(" and ") { if (it is AnyOf) "($it)" else it.toString() }
    }

    class AnyOf internal constructor(val parts: List<ScopeRequirement>) : ScopeRequirement {
        override fun isSatisfiedBy(granted: Set<String>): Boolean = parts.any { it.isSatisfiedBy(granted) }
        override val scopes: Set<SlackScope> get() = parts.flatMapTo(LinkedHashSet()) { it.scopes }
        override fun equals(other: Any?): Boolean = other is AnyOf && other.parts == parts
        override fun hashCode(): Int = parts.hashCode()
        override fun toString(): String = parts.joinToString(" or ") { if (it is AllOf) "($it)" else it.toString() }
    }

    companion object {
        fun allOf(vararg parts: ScopeRequirement): ScopeRequirement {
            val flat = parts.flatMap { if (it is AllOf) it.parts else listOf(it) }.filter { it != None }.distinct()
            return when (flat.size) {
                0 -> None
                1 -> flat.single()
                else -> AllOf(flat)
            }
        }

        fun anyOf(vararg parts: ScopeRequirement): ScopeRequirement {
            if (parts.any { it == None }) return None
            val flat = parts.flatMap { if (it is AnyOf) it.parts else listOf(it) }.distinct()
            require(flat.isNotEmpty()) { "anyOf needs at least one requirement" }
            return if (flat.size == 1) flat.single() else AnyOf(flat)
        }
    }
}

/** Everything [requirements] mention: the scopes an app needs to request to use all of them. */
fun scopesToRequest(requirements: Iterable<ScopeRequirement>): Set<SlackScope> =
    requirements.flatMapTo(LinkedHashSet()) { it.scopes }
