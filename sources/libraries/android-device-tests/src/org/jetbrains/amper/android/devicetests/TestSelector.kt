package org.jetbrains.amper.android.devicetests

sealed interface TestSelector {
    data class ByClass(val classBinaryName: String) : TestSelector
    data class ByMethod(val classBinaryName: String, val methodName: String) : TestSelector
    data class ByClassPattern(val wildcards: String) : TestSelector
}

data class TestSelection(
    val included: List<TestSelector> = [],
    val excluded: List<TestSelector.ByClassPattern> = [],
) {
    internal fun toRunnerArguments(): Map<String, String> {
        if (included.isEmpty() && excluded.isEmpty()) return emptyMap()
        val exclusion = if (excluded.isEmpty()) "" else "(?!${excluded.toAlternatives()})"
        val inclusion = if (included.isEmpty()) ANY_TEST else included.toAlternatives()
        return mapOf(REGEX_ARGUMENT to "^$exclusion$inclusion$")
    }
}

internal fun TestId.toRunnerArguments(): Map<String, String> {
    val method = Regex.escape(methodName ?: METHOD_NAME_OF_WHOLE_CLASS)
    return mapOf("class" to className, REGEX_ARGUMENT to "^${Regex.escape(className)}#$method$")
}

private const val REGEX_ARGUMENT = "tests_regex"
private const val ANY_TEST = ".*"
private const val ANY_METHOD = ".*"
private const val PARAMETERS = """(\[.*])?"""
internal const val METHOD_NAME_OF_WHOLE_CLASS = "null"

private fun List<TestSelector>.toAlternatives(): String = joinToString("|", prefix = "(", postfix = ")") { it.toRegex() }

private fun TestSelector.toRegex(): String = when (this) {
    is TestSelector.ByClass -> "${Regex.escape(classBinaryName)}#$ANY_METHOD"
    is TestSelector.ByMethod ->
        "${Regex.escape(classBinaryName)}#(${Regex.escape(methodName)}$PARAMETERS|$METHOD_NAME_OF_WHOLE_CLASS)"
    is TestSelector.ByClassPattern -> "${wildcards.wildcardsToRegex()}#$ANY_METHOD"
}

private fun String.wildcardsToRegex(): String = map {
    when (it) {
        '*' -> "[^#]*"
        '?' -> "[^#]"
        else -> Regex.escape(it.toString())
    }
}.joinToString("")
