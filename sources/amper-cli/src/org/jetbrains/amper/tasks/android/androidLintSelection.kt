package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("org.jetbrains.amper.tasks.android.androidLintSelection")

private data class LibraryToLint(val module: AmperModule, val buildType: BuildType?)

internal fun List<AndroidLintTask>.select(
    variants: Set<BuildVariant>,
    selectedModules: Set<AmperModule>,
    namedModules: Set<AmperModule>,
): List<AndroidLintTask> {
    logDeviceTestsLeftOut(selectedModules)
    val [appsInVariant, appsInOtherVariants] = filter { it.isOfApp && it.module in selectedModules }
        .partition { it.variant in variants }
    val usedOnlyByOtherVariants = appsInOtherVariants.usedModules() - appsInVariant.usedModules()

    val usedLibraries = appsInVariant.flatMap { app -> app.usedModules.map { LibraryToLint(it, app.buildType) } }
    val selectedLibraries = (selectedModules - (usedOnlyByOtherVariants - namedModules))
        .flatMap { module -> variants.map { LibraryToLint(module, it.buildType) } }
    val librariesToLint = (usedLibraries + selectedLibraries).toSet()

    return appsInVariant + filter { !it.isOfApp && LibraryToLint(it.module, it.buildType) in librariesToLint }
}

private fun logDeviceTestsLeftOut(selectedModules: Set<AmperModule>) {
    val deviceTests = selectedModules.filter { it.type == ProductType.ANDROID_TEST }
    if (deviceTests.isEmpty()) return
    val modules = deviceTests.map { it.userReadableName }.sorted().joinToString()
    logger.info("The check 'lint' leaves out modules of device tests, because it doesn't check test sources: $modules")
}

private fun List<AndroidLintTask>.usedModules(): Set<AmperModule> = flatMapTo(mutableSetOf()) { it.usedModules }
