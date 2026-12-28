package com.fantamomo.sow.server.data.config

import org.slf4j.LoggerFactory
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.MarkedYAMLException
import org.yaml.snakeyaml.error.YAMLException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.time.Duration

abstract class ConfigSection internal constructor(internal val key: String?) {
    internal val values: List<ConfigValue<*>>
        field = mutableListOf<ConfigValue<*>>()
    internal val conditions: List<Condition>
        field = mutableListOf<Condition>()

    @Volatile
    internal var state: Resolved = Resolved.NotLoaded

    internal val parent: ConfigSection? by lazy { if (key == null) null else findParent() }

    internal val sections: List<ConfigSection> by lazy { discoverSections() }

    internal val lineage: List<ConfigSection> by lazy { parent?.lineage.orEmpty() + this }

    val sectionPath: String by lazy { parent?.childPath(key!!) ?: "" }

    internal fun childPath(childKey: String) = if (sectionPath.isEmpty()) childKey else "$sectionPath.$childKey"

    val isActive: Boolean
        get() = when (state) {
            is Resolved.Present -> true
            is Resolved.Inactive -> false
            else -> throw ConfigAccessException("Config is not loaded yet (tried to read section '$sectionPath'), call load() first")
        }

    internal fun allValues(): List<ConfigValue<*>> = values + sections.flatMap { it.allValues() }

    internal fun allSections(): List<ConfigSection> = listOf(this) + sections.flatMap { it.allSections() }

    fun <T : Any> value(key: String, type: ConfigType<T>): ConfigValue<T> {
        require(key.isNotBlank() && '.' !in key) { "Invalid config key '$key' in ${javaClass.name}" }
        require(values.none { it.key == key }) { "Duplicate config key '$key' in ${javaClass.name}" }
        return ConfigValue<T>(this, key, type, isNullable = false).also { values += it }
    }

    fun string(key: String) = value(key, StringType)
    fun integer(key: String) = value(key, IntType)
    fun long(key: String) = value(key, LongType)
    fun double(key: String) = value(key, DoubleType)
    fun bool(key: String) = value(key, BooleanType)
    fun duration(key: String): ConfigValue<Duration> = value(key, DurationType)
    inline fun <reified E : Enum<E>> enumeration(key: String) = value(key, EnumType(E::class.java))
    fun <E : Any> list(key: String, elementType: ConfigType<E>) = value(key, ListType(elementType))

    protected fun onlyIf(condition: Condition) {
        conditions += condition
    }

    protected fun <V> onlyIf(other: ConfigValue<V>, expected: V) = onlyIf(other eq expected)

    internal fun replace(old: ConfigValue<*>, new: ConfigValue<*>) {
        val index = values.indexOf(old)
        check(index >= 0) { "'${old.key}' was already replaced; call nullable() only once, on the original value" }
        values[index] = new
    }

    private fun findParent(): ConfigSection {
        val outer = javaClass.declaringClass
        return outer?.objectInstance() as? ConfigSection
            ?: error("Section ${javaClass.name} must be a nested object inside a ConfigSpec or another Section")
    }

    private fun discoverSections(): List<ConfigSection> {
        val found = javaClass.declaredClasses
            .filter { ConfigSection::class.java.isAssignableFrom(it) }
            .map { it.objectInstance() as? ConfigSection ?: error("Section ${it.name} must be an object") }
            .sortedBy { it.key }
        val keys = values.map { it.key } + found.map { it.key!! }
        keys.groupBy { it }.filterValues { it.size > 1 }.keys.firstOrNull()?.let {
            error("Duplicate config key '$it' in ${javaClass.name} (used by a value and/or several sections)")
        }
        return found
    }

    private fun Class<*>.objectInstance(): Any? =
        runCatching { getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null) }.getOrNull()

    override fun toString(): String = "ConfigSection(${sectionPath.ifEmpty { "<root>" }})"
}

abstract class Section(key: String) : ConfigSection(key) {
    init {
        require(key.isNotBlank() && '.' !in key) { "Invalid section key '$key'" }
    }
}

class ConfigReport(val source: String, val warnings: List<String>)

abstract class ConfigSpec : ConfigSection(null) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Volatile
    var loadedFrom: String? = null
        private set

    val isLoaded: Boolean get() = loadedFrom != null

    fun load(
        file: Path = Path.of("config.yml"),
        strict: Boolean = false,
        env: (String) -> String? = System::getenv,
    ): ConfigReport {
        val source = file.toString()
        val text = if (file.exists()) file.readText() else {
            logger.warn("Config file {} not found, using defaults and environment variables", file.toAbsolutePath())
            ""
        }
        return loadFromString(text, source, strict, env)
    }

    fun loadFromString(
        yaml: String,
        source: String = "<string>",
        strict: Boolean = false,
        env: (String) -> String? = System::getenv,
    ): ConfigReport = loadFromMap(parseYaml(yaml, source), source, strict, env)

    @Synchronized
    fun loadFromMap(
        data: Map<*, *>,
        source: String = "<map>",
        strict: Boolean = false,
        env: (String) -> String? = System::getenv,
    ): ConfigReport {
        val result = ConfigLoader(this, data, strict, env).run()
        if (result.problems.isNotEmpty()) throw ConfigException(source, result.problems)

        result.values.forEach { [value, state] -> value.state = state }
        result.sections.forEach { [section, state] -> section.state = state }
        this.loadedFrom = source

        result.warnings.forEach { logger.warn("Config ({}): {}", source, it) }
        logger.info("Loaded configuration from {}", source)
        return ConfigReport(source, result.warnings)
    }

    private fun parseYaml(text: String, source: String): Map<*, *> {
        val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
        val parsed = try {
            Yaml(SafeConstructor(options)).load<Any?>(text)
        } catch (e: MarkedYAMLException) {
            val mark = e.problemMark
            val where = if (mark != null) "line ${mark.line + 1}, column ${mark.column + 1}: " else ""
            throw ConfigException(source, listOf(ConfigProblem("", "invalid YAML, $where${e.problem ?: e.message}")))
        } catch (e: YAMLException) {
            throw ConfigException(source, listOf(ConfigProblem("", "invalid YAML: ${e.message}")))
        }
        return when (parsed) {
            null -> emptyMap<String, Any?>()
            is Map<*, *> -> parsed
            else -> throw ConfigException(source, listOf(ConfigProblem("", "expected a section, got ${describeRaw(parsed)}")))
        }
    }
}
