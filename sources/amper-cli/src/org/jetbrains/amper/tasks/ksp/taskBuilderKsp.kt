/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.ksp

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.isDescendantOf
import org.jetbrains.amper.frontend.kotlinVersion
import org.jetbrains.amper.frontend.schema.UnscopedModuleDependency
import org.jetbrains.amper.frontend.schema.enabled
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.android.GetAndroidPlatformJarTask
import org.jetbrains.amper.tasks.android.TransformAarExternalDependenciesTask
import org.jetbrains.amper.tasks.compilationTaskNameFor
import org.jetbrains.amper.tasks.dependencyCompileTaskNameFor
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspathTask
import org.jetbrains.amper.tasks.jvm.ProvideJdkTask
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.tasks.native.ProvideKotlinNativeCompilerTask
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.androidBuildVariants

fun ProjectTasksBuilder.setupKspTasks() {
    val kspCompilations = allModules()
        .alsoPlatforms()
        .alsoTests()
        .filter { it.usesKsp }

    kspCompilations
        .withEach {
            val processorDRTaskName = ResolveKspProcessorDependenciesTask.Name(Compilation(module, platform, isTest))
            tasks.registerTask {
                ResolveKspProcessorDependenciesTask(
                    taskName = processorDRTaskName,
                    module = module,
                    fragments = fragments,
                    userCacheRoot = context.userCacheRoot,
                    incrementalCache = context.incrementalCache,
                )
            }

            // settings.kotlin.ksp.processors can't provide real AmperModule instances for now, because they are
            // parsed directly from the config files (there is no conversion like for Module -> AmperModule).
            // This is why we use paths + the module source right now to find the actual AmperModule objects.
            // TODO rework AmperModule settings so we can use different types in parsing and processing
            val processorModuleDepsPaths = fragments.flatMap { it.settings.kotlin.ksp.processors }
                .filterIsInstance<UnscopedModuleDependency>()
                .map { it.path }
            val processorModuleDeps = model.modules.filter { it.source.moduleDir in processorModuleDepsPaths }

            val processorClasspathTaskName = KspProcessorClasspathTask.Name(Compilation(module, platform, isTest))
            tasks.registerTask {
                KspProcessorClasspathTask(
                    module = module,
                    isTest = isTest,
                    taskName = processorClasspathTaskName,
                    externalDependencies = dependOn(processorDRTaskName),
                    runtimeClasspathDependencies = processorModuleDeps.map { processorModuleDep ->
                        dependOn(JvmRuntimeClasspathTask.Name(Compilation(
                            module = processorModuleDep,
                            platform = Platform.JVM,
                            isTest = false,
                        )))
                    },
                )
            }
        }

    kspCompilations
        .flatMap { it.kspVariants() }
        .withEach {
            val kspTaskName = kspTaskName()
            val androidVariant = variant.takeIf { platform == Platform.ANDROID }
            tasks.registerTask {
                // we also need all compile dependencies when passing code to KSP (for resolution)
                // TODO create a general compileClasspath task for reuse?
                val compilationDependencies = mutableListOf<TaskDependency<TaskResult>>()
                val classpathElements: MutableList<TaskDependency<ClasspathProvider>> = []

                classpathElements += dependOn(ResolveExternalDependenciesTask.Name(resolutionCompilation))
                if (platform.isDescendantOf(Platform.ANDROID)) {
                    classpathElements += dependOn(TransformAarExternalDependenciesTask.Name(resolutionCompilation))
                    // The Android platform jar (android.jar) is part of the compilation classpath, and processors
                    // need it to resolve references to Android SDK types
                    classpathElements += dependOn(GetAndroidPlatformJarTask.Name(Compilation(module, platform, isTest)))
                }

                val compilesToJvmClasses = platform == Platform.ANDROID || platform == Platform.JVM
                if (isTest) {
                    // test compilation depends on main classes
                    if (compilesToJvmClasses) {
                        classpathElements += dependOn(JvmCompileTask.Name(Compilation(module, platform, isTest = false, androidVariant)))
                    } else {
                        compilationDependencies += dependOn(compilationTaskNameFor(module, platform, isTest = false, buildType))
                    }
                }
                modulesInScope(ResolutionScope.COMPILE).forEach { dependencyModule ->
                    if (compilesToJvmClasses) {
                        classpathElements += dependOn(dependencyCompileTaskNameFor(dependencyModule, platform, buildType))
                    } else {
                        compilationDependencies += dependOn(
                            compilationTaskNameFor(dependencyModule, platform, isTest = false, buildType)
                        )
                    }
                    // TODO add transitive 'exported' dependencies from module deps
                }
                KspTask(
                    module = module,
                    isTest = isTest,
                    fragments = fragments,
                    platform = platform,
                    androidVariant = androidVariant,
                    buildOutputRoot = context.buildOutputRoot,
                    userCacheRoot = context.userCacheRoot,
                    taskOutputRoot = context.getTaskOutputPath(kspTaskName),
                    taskName = kspTaskName,
                    incrementalCache = context.incrementalCache,
                    tempRoot = context.projectTempRoot,
                    processRunner = context.processRunner,
                    jdkDependency = dependOn(ProvideJdkTask.Name(fragments.first().settings.jvm.jdk)),
                    processorClasspathDependency =
                        dependOn(KspProcessorClasspathTask.Name(Compilation(module, platform, isTest))),
                    nativeCompilerDependency = if (platform.isDescendantOf(Platform.NATIVE)) {
                        dependOn(ProvideKotlinNativeCompilerTask.Name(module.kotlinVersion))
                    } else null,
                    classpathElements = classpathElements,
                    compilationDependencies = compilationDependencies,
                )
            }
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

internal fun ModuleSequenceCtx.kspTaskName(): KspTask.Name =
    KspTask.Name(Compilation(module, platform, isTest, variant.takeIf { it != BuildVariant.Debug }))
