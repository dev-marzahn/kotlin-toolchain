package org.jetbrains.amper.junit.listeners

import org.jetbrains.amper.junit.selection.TestSelection
import org.junit.platform.engine.FilterResult
import org.junit.platform.engine.TestDescriptor
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.engine.support.descriptor.MethodSource
import org.junit.platform.launcher.PostDiscoveryFilter
import java.lang.reflect.Modifier
import kotlin.jvm.optionals.getOrNull

@Suppress("unused")
class TestSelectionFilter : PostDiscoveryFilter {

    private val selection = TestSelection.takeFromSystemProperties()

    override fun apply(descriptor: TestDescriptor): FilterResult =
        FilterResult.includedIf(selection == null || selection.selects(descriptor))
}

private fun TestSelection.selects(descriptor: TestDescriptor): Boolean {
    val sources = generateSequence(descriptor) { it.parent.getOrNull() }.mapNotNull { it.source.getOrNull() }.toList()
    val classes = sources.filterIsInstance<ClassSource>()
    if (classes.isReachedThroughAnotherTestClass()) return selects(classes.last())
    return classes.any { selects(it) } ||
            sources.filterIsInstance<MethodSource>().any { method -> method.possibleNames().any { it in tests } }
}

private fun TestSelection.selects(source: ClassSource): Boolean = classRegexes.any { it.matches(source.className) }

private fun List<ClassSource>.isReachedThroughAnotherTestClass(): Boolean =
    dropLast(1).any { Modifier.isStatic(it.getJavaClass().modifiers) }

private fun MethodSource.possibleNames(): Sequence<String> = sequence {
    val name = "$className#$methodName"
    yield(name)
    val parameterTypes = methodParameterTypes.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
    yield("$name(${parameterTypes.joinToString(",")})")
    yield("$name(${parameterTypes.joinToString(",") { it.withArrayBrackets() }})")
}

private fun String.withArrayBrackets(): String =
    if (startsWith("[")) Class.forName(this, false, Thread.currentThread().contextClassLoader).typeName else this
