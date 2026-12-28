package com.fantamomo.sow.server.data.config

internal class ConfigLoader(
    private val root: ConfigSection,
    private val data: Map<*, *>,
    private val strict: Boolean,
    private val env: (String) -> String?,
) {
    class Result(
        val values: Map<ConfigValue<*>, Resolved>,
        val sections: Map<ConfigSection, Resolved>,
        val problems: List<ConfigProblem>,
        val warnings: List<String>,
    )

    private val problems = mutableListOf<ConfigProblem>()
    private val warnings = mutableListOf<String>()
    private val values = LinkedHashMap<ConfigValue<*>, Resolved>()
    private val sections = LinkedHashMap<ConfigSection, Resolved>()
    private val resolving = mutableListOf<ConfigValue<*>>()
    private val resolvingSections = mutableSetOf<ConfigSection>()

    private class Unavailable(val failed: Boolean) : RuntimeException(null, null, false, false)

    private val context = object : ConditionContext {
        @Suppress("UNCHECKED_CAST")
        override fun <V> get(value: ConfigValue<V>): V = when (val r = resolve(value)) {
            is Resolved.Present -> r.value as V
            is Resolved.Inactive -> throw Unavailable(failed = false)
            else -> throw Unavailable(failed = true)
        }
    }

    fun run(): Result {
        root.allSections().forEach(::resolveSection)
        root.allValues().forEach(::resolve)
        checkKeys(root, data)
        if (problems.isEmpty() && values.values.any { it == Resolved.Failed }) {
            problems += ConfigProblem("", "configuration could not be resolved") // should not happen
        }
        return Result(values, sections, problems, warnings)
    }

    private fun resolveSection(section: ConfigSection): Resolved {
        sections[section]?.let { return it }
        check(resolvingSections.add(section)) { "Config condition cycle: section '${section.sectionPath}' depends on itself" }
        try {
            val parentState = section.parent?.let(::resolveSection)
            val state = if (parentState != null && parentState !is Resolved.Present) parentState
            else evaluate(section.conditions) ?: Resolved.Present(Unit)
            return state.also { sections[section] = it }
        } finally {
            resolvingSections -= section
        }
    }

    private fun evaluate(conditions: List<Condition>): Resolved? {
        for (condition in conditions) {
            val ok = try {
                condition.test(context)
            } catch (e: Unavailable) {
                if (e.failed) return Resolved.Failed else false
            }
            if (!ok) return Resolved.Inactive("it requires ${condition.description}")
        }
        return null
    }

    private fun resolve(value: ConfigValue<*>): Resolved {
        values[value]?.let { return it }
        check(value !in resolving) {
            "Config condition cycle: " + (resolving.dropWhile { it != value } + value).joinToString(" -> ") { it.path }
        }
        resolving += value
        try {
            return compute(value).also { values[value] = it }
        } finally {
            resolving.removeAt(resolving.lastIndex)
        }
    }

    private fun compute(value: ConfigValue<*>): Resolved {
        val sectionState = resolveSection(value.owner)
        if (sectionState !is Resolved.Present) return sectionState
        evaluate(value.conditions)?.let { return it }

        val (raw, origin) = when (val found = lookup(value)) {
            Lookup.Broken -> return Resolved.Failed // the broken section is reported by checkKeys
            Lookup.Missing -> return missing(value)
            is Lookup.Found -> found
        }

        val parsed = try {
            @Suppress("UNCHECKED_CAST")
            (value.type as ConfigType<Any>).parseSafely(raw)
        } catch (e: InvalidValueException) {
            var message = e.message.orEmpty()
            if (value.isSecret && raw !is Map<*, *> && raw !is List<*>) message = message.replace(raw.toString(), "***")
            problems += ConfigProblem(value.path + e.subPath, message, origin)
            return Resolved.Failed
        }

        val failed = value.checks.filterNot { it.predicate(parsed) }
        if (failed.isNotEmpty()) {
            failed.forEach { problems += ConfigProblem(value.path, "${it.message}, got ${value.format(parsed)}", origin) }
            return Resolved.Failed
        }
        return Resolved.Present(parsed)
    }

    private fun missing(value: ConfigValue<*>): Resolved {
        if (value.hasDefault) return Resolved.Present(value.default)
        if (value.isNullable) return Resolved.Present(null)

        val requiredBy = (value.owner.lineage.flatMap { it.conditions } + value.conditions)
        val message = buildString {
            append("missing required value")
            if (requiredBy.isNotEmpty()) append(" (required because ").append(requiredBy.joinToString(" and ")).append(')')
            value.envName?.let { append("; set it in the file or via environment variable ").append(it) }
        }
        problems += ConfigProblem(value.path, message)
        return Resolved.Failed
    }

    private sealed interface Lookup {
        data object Missing : Lookup
        data object Broken : Lookup
        data class Found(val raw: Any, val origin: String?) : Lookup
    }

    private fun lookup(value: ConfigValue<*>): Lookup {
        value.envName?.let { name ->
            env(name)?.takeIf { it.isNotEmpty() }?.let { return Lookup.Found(it, "environment variable $name") }
        }
        var node: Map<*, *> = data
        for (section in value.owner.lineage.drop(1)) {
            node = when (val child = node[section.key]) {
                null -> return Lookup.Missing
                is Map<*, *> -> child
                else -> return Lookup.Broken
            }
        }
        return node[value.key]?.let { Lookup.Found(it, null) } ?: Lookup.Missing
    }

    private fun checkKeys(section: ConfigSection, map: Map<*, *>) {
        for ([rawKey, raw] in map) {
            val key = rawKey.toString()
            val path = section.childPath(key)
            val value = section.values.find { it.key == key }
            val sub = section.sections.find { it.key == key }
            when {
                value != null -> {
                    val state = values[value]
                    if (raw != null && state is Resolved.Inactive && resolveSection(section) is Resolved.Present) {
                        warnings += "'$path' is set but ignored, because ${state.reason}"
                    }
                }

                sub != null -> when (raw) {
                    null -> Unit
                    !is Map<*, *> -> problems += ConfigProblem(path, "expected a section, got ${describeRaw(raw)}")
                    else -> when (val state = sections[sub]) {
                        is Resolved.Inactive ->
                            if (resolveSection(section) is Resolved.Present) {
                                warnings += "section '$path' is set but ignored, because ${state.reason}"
                            }
                        else -> checkKeys(sub, raw)
                    }
                }

                else -> {
                    val message = "unknown key" + suggest(key, section)?.let { " (did you mean '$it'?)" }.orEmpty()
                    if (strict) problems += ConfigProblem(path, message) else warnings += "'$path': $message"
                }
            }
        }
    }

    private fun suggest(key: String, section: ConfigSection): String? {
        val candidates = section.values.map { it.key } + section.sections.map { it.key!! }
        candidates.firstOrNull { it.equals(key, ignoreCase = true) }?.let { return it }
        return candidates
            .map { it to levenshtein(key.lowercase(), it.lowercase()) }
            .filter { [candidate, distance] -> distance <= maxOf(1, candidate.length / 3) }
            .minByOrNull { it.second }?.first
    }

    // a really complicated method
    private fun levenshtein(a: String, b: String): Int {
        val d = Array(a.length + 1) { i -> IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }
}
