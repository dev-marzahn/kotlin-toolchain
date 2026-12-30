package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant

private data class LibraryToLint(val module: AmperModule, val buildType: BuildType?)

internal fun List<AndroidLintTask>.select(
    variants: Set<BuildVariant>,
    selectedModules: Set<AmperModule>,
    namedModules: Set<AmperModule>,
): List<AndroidLintTask> {
    val [appsInVariant, appsInOtherVariants] =
        filter { it.isOfApp && it.module in selectedModules }
        .partition { it.variant in variants }
    val usedOnlyByOtherVariants = appsInOtherVariants.usedModules() - appsInVariant.usedModules()

    val usedLibraries = appsInVariant.flatMap { app -> app.usedModules.map { LibraryToLint(it, app.buildType) } }
    val selectedLibraries = (selectedModules - (usedOnlyByOtherVariants - namedModules))
        .flatMap { module -> variants.map { LibraryToLint(module, it.buildType) } }
    val librariesToLint = (usedLibraries + selectedLibraries).toSet()

    return appsInVariant + filter { !it.isOfApp && LibraryToLint(it.module, it.buildType) in librariesToLint }
}

private fun List<AndroidLintTask>.usedModules(): Set<AmperModule> = flatMapTo(mutableSetOf()) { it.usedModules }
