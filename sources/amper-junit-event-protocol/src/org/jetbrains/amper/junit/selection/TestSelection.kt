package org.jetbrains.amper.junit.selection

private const val ClassRegexPrefix = "org.jetbrains.amper.junit.selection.class."
private const val TestPrefix = "org.jetbrains.amper.junit.selection.test."

class TestSelection(
    val classRegexes: List<Regex>,
    val tests: Set<String>,
) {
    fun toSystemProperties(): Map<String, String> =
        classRegexes.map { it.pattern }.numberedWith(ClassRegexPrefix) + tests.numberedWith(TestPrefix)

    companion object {
        fun takeFromSystemProperties(): TestSelection? {
            val classRegexes = takeSystemPropertiesWith(ClassRegexPrefix).map { Regex(it) }
            val tests = takeSystemPropertiesWith(TestPrefix).toSet()
            return if (classRegexes.isEmpty() && tests.isEmpty()) null else TestSelection(classRegexes, tests)
        }
    }
}

private fun Iterable<String>.numberedWith(prefix: String): Map<String, String> =
    withIndex().associate { [index, value] -> "$prefix$index" to value }

private fun takeSystemPropertiesWith(prefix: String): List<String> =
    System.getProperties().stringPropertyNames()
        .filter { it.startsWith(prefix) }
        .map { System.clearProperty(it) }
