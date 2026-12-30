/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.ksp

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.isDescendantOf
import org.jetbrains.amper.frontend.kotlinVersion
import org.jetbrains.amper.frontend.schema.UnscopedModuleDependency
import org.jetbrains.amper.frontend.schema.enabled
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.android.AndroidModuleTaskType
import org.jetbrains.amper.tasks.compilationTaskNameFor
import org.jetbrains.amper.tasks.dependencyCompilationTaskNameFor
import org.jetbrains.amper.tasks.getTaskName
import org.jetbrains.amper.tasks.jvm.provideJdkTaskName
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.tasks.native.kotlinNativeCompilerProvisionTaskName
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.androidBuildVariants

fun ProjectTasksBuilder.setupKspTasks() {
    val kspCompilations = allModules()
        .alsoPlatforms()
        .alsoTests()
        .filter { it.usesKsp }

    kspCompilations
        .withEach {
            val processorDRTaskName = CommonTaskType.KspProcessorDependencies.getTaskName(module, platform, isTest)
            tasks.registerTask(
                task = ResolveKspProcessorDependenciesTask(
                    taskName = processorDRTaskName,
                    module = module,
                    fragments = fragments,
                    userCacheRoot = context.userCacheRoot,
                    incrementalCache = context.incrementalCache,
                )
            )

            // settings.kotlin.ksp.processors can't provide real AmperModule instances for now, because they are
            // parsed directly from the config files (there is no conversion like for Module -> AmperModule).
            // This is why we use paths + the module source right now to find the actual AmperModule objects.
            // TODO rework AmperModule settings so we can use different types in parsing and processing
            val processorModuleDepsPaths = fragments.flatMap { it.settings.kotlin.ksp.processors }
                .filterIsInstance<UnscopedModuleDependency>()
                .map { it.path }
            val processorModuleDeps = model.modules.filter { it.source.moduleDir in processorModuleDepsPaths }

            val processorClasspathTaskName = CommonTaskType.KspProcessorClasspath.getTaskName(module, platform, isTest)
            tasks.registerTask(
                task = KspProcessorClasspathTask(
                    module = module,
                    isTest = isTest,
                    taskName = processorClasspathTaskName,
                ),
                dependsOn = buildList {
                    add(processorDRTaskName)
                    addAll(processorModuleDeps.map { processorModuleDep ->
                        CommonTaskType.RuntimeClasspath.getTaskName(
                            module = processorModuleDep,
                            platform = Platform.JVM,
                            isTest = false,
                        )
                    })
                }
            )
        }

    kspCompilations
        .flatMap { it.kspVariants() }
        .withEach {
            val kspTaskName = kspTaskName()
            tasks.registerTask(
                task = KspTask(
                    module = module,
                    isTest = isTest,
                    fragments = fragments,
                    platform = platform,
                    androidVariant = variant.takeIf { platform == Platform.ANDROID },
                    buildOutputRoot = context.buildOutputRoot,
                    userCacheRoot = context.userCacheRoot,
                    taskOutputRoot = context.getTaskOutputPath(kspTaskName),
                    taskName = kspTaskName,
                    incrementalCache = context.incrementalCache,
                    tempRoot = context.projectTempRoot,
                    processRunner = context.processRunner
                ),
                dependsOn = buildList {
                    add(provideJdkTaskName(fragments.first().settings.jvm.jdk))
                    if (platform.isDescendantOf(Platform.NATIVE)) {
                        add(kotlinNativeCompilerProvisionTaskName(module.kotlinVersion))
                    }
                    add(CommonTaskType.KspProcessorClasspath.getTaskName(module, platform, isTest))

                    // we also need all compile dependencies when passing code to KSP (for resolution)
                    // TODO create a general compileClasspath task for reuse?
                    add(resolutionTaskName(CommonTaskType.Dependencies))
                    if (platform.isDescendantOf(Platform.ANDROID)) {
                        add(resolutionTaskName(CommonTaskType.TransformDependencies))
                        // The Android platform jar (android.jar) is part of the compilation classpath, and processors
                        // need it to resolve references to Android SDK types
                        add(AndroidModuleTaskType.InstallPlatform.getTaskName(module, platform, isTest))
                    }
                    if (isTest) {
                        // test compilation depends on main classes
                        add(compilationTaskNameFor(module, platform, isTest = false, variant))
                    }
                    modulesInScope(ResolutionScope.COMPILE).forEach {
                        add(dependencyCompilationTaskNameFor(it, platform, variant))

                        // TODO add transitive 'exported' dependencies from module deps
                    }
                },
            )
        }

    // TODO register KSP tasks on common fragments
    //   How? Should we do each fragment with more than 2 platforms + its fragment dependencies?
}

private val ModuleSequenceCtx.fragments: List<Fragment>
    get() = module.fragments.filter { it.isTest == isTest && it.platforms.contains(platform) }

private val ModuleSequenceCtx.usesKsp: Boolean
    get() = fragments.any { it.settings.kotlin.ksp.enabled }

private fun ModuleSequenceCtx.kspVariants(): List<ModuleSequenceCtx> =
    if (platform == Platform.ANDROID) module.androidBuildVariants.map(::inAndroidVariant) else [this]

private fun ModuleSequenceCtx.kspTaskName(): TaskName =
    if (variant == BuildVariant.Debug) {
        CommonTaskType.Ksp.getTaskName(module, platform, isTest)
    } else {
        CommonTaskType.Ksp.getTaskName(module, platform, isTest, variant)
    }
