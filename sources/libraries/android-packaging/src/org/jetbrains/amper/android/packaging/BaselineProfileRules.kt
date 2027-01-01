package org.jetbrains.amper.android.packaging

import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.io.path.readText

private const val MAX_REPORTED_RULES = 10
private const val CLASS_NAME = """[L*?](?:(?!->)[^;()#\s])*;?"""

private val classRule = Regex("""($CLASS_NAME)(?:\s.*)?""")
private val methodRule = Regex("""([HSP]+)($CLASS_NAME)->([^;()#]+)\(([^()#]*)\)([^;()#\s+]+;?)(?:\+.*)?\s*""")

private val exactClass = Regex("L[^;]+;")
private val exactParameters = Regex("""(?:\[*(?:[ZBCSIJFD]|L[^;]+;))*""")
private val exactReturnType = Regex("""V|\[*(?:[ZBCSIJFD]|L[^;]+;)""")

private val wildcards = mapOf(
    "**" to """[-\w$<>/;\[\]]*""",
    "*" to """[-\w$<>\[\]]*""",
    "?" to """[\w<>\[\]]""",
)
private val wildcardOrText = Regex("""\*\*|\*|\?|[^*?]+""")

internal class BaselineProfileRules private constructor(
    private val exact: BaselineProfile,
    private val typePatterns: List<NamePattern>,
    private val methodPatterns: List<MethodPattern>,
) {
    fun withWildcardsExpandedFor(classes: Sequence<ProfileableClass>): BaselineProfile = exact + wildcardMatches(classes)

    private fun wildcardMatches(classes: Sequence<ProfileableClass>): BaselineProfile {
        val types = mutableSetOf<String>()
        val methods = mutableMapOf<MethodSignature, Set<ProfileFlag>>()
        classes.forEach { candidate ->
            if (typePatterns.any { it.matches(candidate.type) }) types += candidate.type
            val patternsOfClass = methodPatterns.filter { it.type.matches(candidate.type) }
            if (patternsOfClass.isNotEmpty()) {
                candidate.methods.forEach { method ->
                    val flags = patternsOfClass.filter { it.matchesMemberOf(method) }.flatMapTo(mutableSetOf()) { it.flags }
                    if (flags.isNotEmpty()) methods[method] = flags
                }
            }
        }
        return BaselineProfile(types, methods)
    }

    companion object {
        fun read(files: List<Path>): BaselineProfileRules {
            val lines = files.flatMap { file ->
                file.readText().lines()
                    .mapIndexed { index, text -> RuleLine(file, number = index + 1, text) }
                    .filterNot { it.isIgnored }
            }
            val rules = lines.map { it.parse() }
            val unreadable = lines.filterIndexed { index, _ -> rules[index] == null }
            if (unreadable.isNotEmpty()) throw AndroidPackagingException(describe(unreadable))
            return of(rules.filterNotNull())
        }

        fun readExpanded(file: Path): BaselineProfile {
            val rules = read([file])
            check(rules.typePatterns.isEmpty() && rules.methodPatterns.isEmpty()) { "Unexpanded wildcards in $file" }
            return rules.exact
        }

        private fun of(rules: List<ProfileRule>): BaselineProfileRules {
            val [exactRules, patterns] = rules.partition { it.isExact }
            return BaselineProfileRules(
                exact = BaselineProfile(
                    types = exactRules.filterIsInstance<TypeRule>().mapTo(mutableSetOf()) { it.type.text },
                    methods = exactRules.filterIsInstance<MethodPattern>()
                        .groupingBy { it.toSignature() }
                        .fold(emptySet()) { flags, rule -> flags + rule.flags },
                ),
                typePatterns = patterns.filterIsInstance<TypeRule>().map { it.type }.distinct(),
                methodPatterns = patterns.filterIsInstance<MethodPattern>().distinct(),
            )
        }

        private fun describe(unreadable: List<RuleLine>): String =
            unreadable.joinToString(
                separator = "\n",
                prefix = "These rules of a baseline profile can't be read:\n",
                postfix = "\nA rule names a class, such as 'Lcom/example/Main;', or a method after one or more of the " +
                        "letters H, S and P, such as 'HSPLcom/example/Main;->start()V'.",
                limit = MAX_REPORTED_RULES,
                truncated = "  - and ${unreadable.size - MAX_REPORTED_RULES} more",
            ) { "  - ${it.file.pathString}:${it.number}: ${it.text}" }
    }
}

private class RuleLine(val file: Path, val number: Int, val text: String) {
    val isIgnored: Boolean
        get() = text.isBlank() || text.startsWith('#') || text.startsWith('[')

    fun parse(): ProfileRule? = parseMethodRule() ?: parseClassRule()

    private fun parseClassRule(): ProfileRule? {
        val match = classRule.matchEntire(text) ?: return null
        val type = NamePattern(match.groupValues[1])
        return TypeRule(type).takeIf { type.isPatternOr(exactClass) }
    }

    private fun parseMethodRule(): ProfileRule? {
        val match = methodRule.matchEntire(text) ?: return null
        val [flags, type, name, parameters, returnType] = match.destructured
        return MethodPattern(
            flags = ProfileFlag.entries.filterTo(mutableSetOf()) { it.letter in flags },
            type = NamePattern(type),
            name = NamePattern(name),
            parameters = NamePattern(parameters),
            returnType = NamePattern(returnType),
        ).takeIf {
            it.type.isPatternOr(exactClass) &&
                    it.parameters.isPatternOr(exactParameters) &&
                    it.returnType.isPatternOr(exactReturnType)
        }
    }
}

private sealed interface ProfileRule {
    val isExact: Boolean
}

private data class TypeRule(val type: NamePattern) : ProfileRule {
    override val isExact: Boolean
        get() = type.isExact
}

private data class MethodPattern(
    val flags: Set<ProfileFlag>,
    val type: NamePattern,
    val name: NamePattern,
    val parameters: NamePattern,
    val returnType: NamePattern,
) : ProfileRule {
    override val isExact: Boolean
        get() = type.isExact && name.isExact && parameters.isExact && returnType.isExact

    fun toSignature() = MethodSignature(type.text, name.text, parameters.text, returnType.text)

    fun matchesMemberOf(method: MethodSignature): Boolean =
        name.matches(method.name) && parameters.matches(method.parameters) && returnType.matches(method.returnType)
}

private data class NamePattern(val text: String) {
    private val prefix = text.takeWhile { it != '*' && it != '?' }
    private val regex by lazy {
        Regex(wildcardOrText.findAll(text).joinToString("") { wildcards[it.value] ?: Regex.escape(it.value) })
    }

    val isExact: Boolean
        get() = prefix.length == text.length

    fun isPatternOr(exactForm: Regex): Boolean = !isExact || exactForm.matches(text)

    fun matches(value: String): Boolean = if (isExact) value == text else value.startsWith(prefix) && regex.matches(value)
}
