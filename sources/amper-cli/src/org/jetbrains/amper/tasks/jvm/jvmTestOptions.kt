/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.junit.selection.TestSelection
import org.jetbrains.amper.test.FilterMode
import org.jetbrains.amper.test.TestFilter
import org.jetbrains.amper.test.binaryClassName
import org.jetbrains.amper.test.slashToDollar
import org.jetbrains.amper.test.wildcardsToRegex
import java.nio.file.Path

private const val IncludeEverySelectedClass = "--include-classname=.*"

internal data class JUnitDiscovery(
    val options: List<String>,
    val systemProperties: Map<String, String> = emptyMap(),
)

internal fun List<TestFilter>.toJUnitDiscovery(classesRoots: List<Path>): JUnitDiscovery {
    val filters = map { it.toJUnitFilter() }
    val exactNames = filters.filterIsInstance<JUnitFilter.ExactName>()
    val patterns = filters.filterIsInstance<JUnitFilter.ClassPattern>().map { it.regex }
    val restrictions = filters.filterIsInstance<JUnitFilter.Restriction>().map { it.option }
    return when {
        exactNames.isEmpty() -> JUnitDiscovery(scan(classesRoots, patterns) + restrictions)
        patterns.isEmpty() -> JUnitDiscovery(exactNames.map { it.selector } + IncludeEverySelectedClass + restrictions)
        else -> JUnitDiscovery(
            options = scan(classesRoots, patterns + exactNames.flatMap { it.classAndEnclosingClasses() }) + restrictions,
            systemProperties = selectionOf(exactNames, patterns).toSystemProperties(),
        )
    }
}

private sealed interface JUnitFilter {
    sealed interface ExactName : JUnitFilter {
        val className: String
        val selector: String
    }

    data class ExactClass(override val className: String) : ExactName {
        override val selector: String
            get() = "--select-class=$className"
    }

    data class ExactTest(override val className: String, val qualifiedMethodName: String) : ExactName {
        override val selector: String
            get() = "--select-method=$qualifiedMethodName"
    }

    data class ClassPattern(val regex: Regex) : JUnitFilter

    data class Restriction(val option: String) : JUnitFilter
}

private fun TestFilter.toJUnitFilter(): JUnitFilter = when (this) {
    is TestFilter.SpecificTestInclude -> {
        val parameterList = paramTypes?.joinToString(",", prefix = "(", postfix = ")") { it.slashToDollar() }.orEmpty()
        JUnitFilter.ExactTest(binaryClassName, qualifiedMethodName ="$binaryClassName#$testName$parameterList")
    }
    is TestFilter.SpecificSuiteInclude -> JUnitFilter.ExactClass(fullyQualifiedName.slashToDollar())
    is TestFilter.SuitePattern -> {
        val regex = pattern.slashToDollar().wildcardsToRegex()
        when (mode) {
            FilterMode.Include -> JUnitFilter.ClassPattern(Regex(regex))
            FilterMode.Exclude -> JUnitFilter.Restriction("--exclude-classname=$regex")
        }
    }
    is TestFilter.TagExpression -> when (mode) {
        FilterMode.Include -> JUnitFilter.Restriction("--include-tag=$expression")
        FilterMode.Exclude -> JUnitFilter.Restriction("--exclude-tag=$expression")
    }
}

private fun scan(classesRoots: List<Path>, includedClasses: List<Regex>): List<String> =
    classesRoots.map { "--scan-class-path=$it" } + includedClasses.distinctBy { it.pattern }.map { "--include-classname=$it" }

private fun selectionOf(exactNames: List<JUnitFilter.ExactName>, patterns: List<Regex>) = TestSelection(
    classRegexes = patterns + exactNames.filterIsInstance<JUnitFilter.ExactClass>().map { it.className.toLiteralRegex() },
    tests = exactNames.filterIsInstance<JUnitFilter.ExactTest>().map { it.qualifiedMethodName }.toSet(),
)

private fun JUnitFilter.ExactName.classAndEnclosingClasses(): List<Regex> =
    generateSequence(className) { name -> name.substringBeforeLast('$', missingDelimiterValue = "").ifEmpty { null } }
        .map { it.toLiteralRegex() }
        .toList()

private fun String.toLiteralRegex(): Regex = Regex(Regex.escape(this))
