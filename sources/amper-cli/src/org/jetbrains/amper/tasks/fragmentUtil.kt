/*
 * Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks

import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.FragmentDependencyType
import org.jetbrains.amper.frontend.FragmentLink
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.isDescendantOf
import org.jetbrains.amper.tasks.native.NativeTaskType
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant

internal fun compilationTaskNameFor(
    module: AmperModule,
    platform: Platform,
    isTest: Boolean,
    variant: BuildVariant,
): TaskName = when {
    platform.isDescendantOf(Platform.ANDROID) -> CommonTaskType.Compile.getTaskName(
        module = module,
        platform = platform,
        isTest = isTest,
        variant = variant,
    )

    platform.isDescendantOf(Platform.NATIVE) -> NativeTaskType.CompileKLib.getTaskName(
        module = module,
        platform = platform,
        isTest = isTest,
        buildType = variant.buildType,
    )

    else -> CommonTaskType.Compile.getTaskName(
        module = module,
        platform = platform,
        isTest = isTest,
    )
}

internal fun dependencyCompilationTaskNameFor(
    dependency: AmperModule,
    platform: Platform,
    variant: BuildVariant,
): TaskName = compilationTaskNameFor(
    module = dependency,
    platform = dependency.platformProvidedFor(platform),
    isTest = false,
    variant = BuildVariant(variant.buildType),
)

internal fun dependencyJarTaskNameFor(
    dependency: AmperModule,
    platform: Platform,
    buildType: BuildType,
): TaskName {
    val providedPlatform = dependency.platformProvidedFor(platform)
    return CommonTaskType.Jar.getTaskName(
        module = dependency,
        platform = providedPlatform,
        isTest = false,
        buildType = buildType.takeIf { providedPlatform == Platform.ANDROID },
    )
}

internal fun AmperModule.platformProvidedFor(dependentPlatform: Platform): Platform = when {
    dependentPlatform in leafPlatforms -> dependentPlatform
    dependentPlatform == Platform.ANDROID && Platform.JVM in leafPlatforms -> Platform.JVM
    else -> error(
        "Module $userReadableName can't be a dependency of code for ${dependentPlatform.pretty}, because it supports only " +
                "${leafPlatforms.joinToString { it.pretty }}. Should've been forbidden on the frontend level."
    )
}

internal fun refinedLeafFragmentsDependingOn(fragment: Fragment): Collection<LeafFragment> {
    // Fast exit
    if (fragment is LeafFragment) return listOf(fragment)

    val seen = hashSetOf<Fragment>()
    val stack = mutableListOf(fragment)
    return buildList leaves@ {
        while (stack.isNotEmpty()) {  // DFS
            stack.removeLast().takeIf(seen::add)?.let { fragment ->
                if (fragment is LeafFragment)
                    this@leaves.add(fragment)
                fragment.fragmentDependants.asSequence()
                    .filter { it.type == FragmentDependencyType.REFINE }
                    .map(FragmentLink::target)
                    .apply(stack::addAll)
            }
        }
    }
}