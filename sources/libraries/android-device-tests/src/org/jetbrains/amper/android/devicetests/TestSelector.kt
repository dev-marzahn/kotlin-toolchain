package org.jetbrains.amper.android.devicetests

sealed interface TestSelector {
    data class ByClass(val classBinaryName: String) : TestSelector
    data class ByMethod(val classBinaryName: String, val methodName: String) : TestSelector
    data class ByClassPattern(val wildcards: String) : TestSelector
}

private const val ANY_METHOD = ".*"
private const val PARAMETERS = """(\[.*])?"""
internal const val METHOD_NAME_OF_WHOLE_CLASS = "null"

internal fun List<TestSelector>.toRegex(): String = joinToString("|", prefix = "^(", postfix = ")$") { it.toRegex() }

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
