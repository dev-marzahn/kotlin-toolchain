/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli

import org.jetbrains.amper.engine.MaybeBuildTypeAware
import org.jetbrains.amper.engine.MaybePlatformAware
import org.jetbrains.amper.engine.ModuleAware
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.engine.TestTask
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.stdlib.collections.mapToSet
import org.jetbrains.amper.tasks.android.AndroidDeviceTestTask
import org.jetbrains.amper.tasks.android.AndroidLintTask
import org.jetbrains.amper.tasks.android.select
import org.jetbrains.amper.tasks.android.withoutUnselectedDeviceTests
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.currentHostRunnablePlatforms
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("org.jetbrains.amper.cli.taskSelection")

internal fun <T> List<T>.filterByVariantAndReport(
    explicit: Set<BuildVariant>?,
    default: BuildVariant,
): List<T> where T : MaybeBuildTypeAware, T : MaybePlatformAware {
    return if (explicit != null) {
        require(explicit.isNotEmpty())
        val matchingTasks = filter { it.variant == null || it.variant in explicit }
        if (matchingTasks.isNotEmpty() && matchingTasks.all { it.variant == null }) {
            val allPlatforms = matchingTasks.mapNotNull(MaybePlatformAware::platform).distinct()
            logger.warn("Explicit -v/--variant argument is ignored because " +
                    "none of the selected platforms (${formatPlatforms(allPlatforms)}) support build variants.")
        }
        matchingTasks
    } else {
        filter { it.variant == null || it.variant == default }
    }
}

internal fun List<TestTask<*>>.withSelectedDeviceTests(selectedModules: Set<String>?, deviceId: String?): List<TestTask<*>> {
    val testTasks = withoutUnselectedDeviceTests(selectedModules)
    if (testTasks.isEmpty()) {
        userReadableError("There are no tests to run besides the device tests")
    }
    if (deviceId != null && testTasks.none { it is AndroidDeviceTestTask }) {
        logger.warn("The --device-id option has no effect when running no device tests")
    }
    return testTasks
}

internal fun TaskGraph.testTasksToCheck(
    selectedModules: Set<AmperModule>,
    namedModules: Set<AmperModule>,
    requestedVariants: Set<BuildVariant>?,
): List<TestTask<*>> {
    val testTasks = tasks.filterIsInstance<TestTask<*>>().filter {
        it.module in selectedModules && it.platform in currentHostRunnablePlatforms
    }.withoutUnselectedDeviceTests(namedModules.mapToSet { it.userReadableName })
    val tasksToRun = testTasks.filterByVariantAndReport(explicit = requestedVariants, default = BuildVariant.Debug)
    if (requestedVariants != null) warnAboutModulesLeftOut(CheckEntry.Tests, testTasks, tasksToRun)
    return tasksToRun
}

internal fun TaskGraph.lintTasksToCheck(
    selectedModules: Set<AmperModule>,
    namedModules: Set<AmperModule>,
    requestedVariants: Set<BuildVariant>?,
): List<AndroidLintTask> {
    val lintTasks = tasks.filterIsInstance<AndroidLintTask>()
    val tasksToRun = lintTasks.select(requestedVariants ?: setOf(BuildVariant.Debug), selectedModules, namedModules)
    if (requestedVariants != null) {
        val selectedApps = lintTasks.filter { it.isOfApp && it.module in selectedModules }
        warnAboutModulesLeftOut(CheckEntry.AndroidLint, selectedApps, tasksToRun)
    }
    return tasksToRun
}

private fun warnAboutModulesLeftOut(check: CheckEntry, candidates: List<ModuleAware>, tasksToRun: List<ModuleAware>) {
    val modulesLeftOut = candidates.mapToSet { it.module } - tasksToRun.mapToSet { it.module }
    if (modulesLeftOut.isEmpty()) return
    val moduleNames = modulesLeftOut.map { it.userReadableName }.sorted().joinToString()
    logger.warn("The check '${check.name}' leaves out modules without the requested variant: $moduleNames")
}
