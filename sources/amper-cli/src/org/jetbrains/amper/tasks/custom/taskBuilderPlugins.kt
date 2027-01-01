/*
 * Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.fragmentsTargeting
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationArtifactKind
import org.jetbrains.amper.frontend.plugins.generated.ShadowResolutionScope
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.getModuleDependencies
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import org.jetbrains.amper.tasks.jvm.JvmMergedClassesTask

fun ProjectTasksBuilder.setupTasksFromPlugins(moduleDependenciesMap: Map<AmperModule, ModuleDependencies>) {
    if (!includePluginTasks) {
        return
    }

    setupPublishedPluginClasspaths()
    val pluginTaskProcesses = PluginTaskProcesses(context.processRunner, context.jdkProvider)
    allModules().withEach {
        module.tasksFromPlugins.forEach { taskDescription ->
            val taskDependencies = mutableListOf<TaskName<*>>()
            for (sourcesRequest in taskDescription.requestedModuleSources) {
                val fragments = sourcesRequest.from.fragmentsTargeting(Platform.JVM, isTest = false)
                if (sourcesRequest.node.includeGenerated) {
                    val taskName = ModuleSourcesResolveTask.Name(module, taskDescription, sourcesRequest)
                    tasks.registerTask {
                        ModuleSourcesResolveTask(
                            taskName = taskName,
                            fragmentsForSources = fragments,
                            request = sourcesRequest,
                        )
                    }
                    taskDependencies.add(taskName)
                } else {
                    sourcesRequest.node.sourceDirectories =
                        fragments.flatMap { it.sourceDirectories(sourcesRequest.node.kind) }
                }
            }
            taskDependencies += taskDescription.requestedPlatformSources.map { sourcesRequest ->
                val taskName = PlatformSourcesResolveTask.Name(taskDescription, sourcesRequest)
                tasks.registerTask { PlatformSourcesResolveTask(taskName, sourcesRequest) }
                taskName
            }
            taskDependencies += taskDescription.requestedPlatformClasspaths.map { classpathsRequest ->
                registerPlatformClasspathsTask(taskDescription, classpathsRequest)
            }
            taskDependencies += taskDescription.requestedMergedManifests.map { manifestsRequest ->
                registerMergedManifestsTask(taskDescription, manifestsRequest)
            }
            taskDependencies += taskDescription.requestedClasspaths.filter { it.existsInModules }.map { classpathRequest ->
                val resolutionScope = when(classpathRequest.node.scope) {
                    ShadowResolutionScope.Runtime -> ResolutionScope.RUNTIME
                    ShadowResolutionScope.Compile -> ResolutionScope.COMPILE
                }
                val taskName = ResolveClasspathRequestTask.Name(module, taskDescription, classpathRequest)
                val resolveExternalTaskName =
                    ResolveCustomExternalDependenciesTask.Name(module, taskName, classpathRequest)
                tasks.registerTask {
                    ResolveCustomExternalDependenciesTask(
                        taskName = resolveExternalTaskName,
                        module = module,
                        repositories = model.repositoriesForLibrariesOf(taskDescription),
                        mavenResolver = context.mavenResolver,
                        resolutionScope = resolutionScope,
                        localDependencies = classpathRequest.localDependencies,
                        externalDependencies = classpathRequest.externalDependencies,
                    )
                }
                tasks.registerTask {
                    ResolveClasspathRequestTask(
                        taskName = taskName,
                        classpathRequest = classpathRequest,
                        moduleJars = buildList {
                            if (resolutionScope != ResolutionScope.COMPILE) {
                                classpathRequest.localDependencies.forEach { module ->
                                    add(dependOn(JvmClassesJarTask.Name(Compilation(module, Platform.JVM))))
                                    val moduleDependencies = moduleDependenciesMap[module]!!
                                    moduleDependencies.getModuleDependencies(
                                        isTest = false,
                                        platform = Platform.JVM,
                                        dependencyReason = resolutionScope,
                                    ).forEach {
                                        add(dependOn(JvmClassesJarTask.Name(Compilation(it, Platform.JVM))))
                                    }
                                }
                            }
                        },
                        externalDependencies = dependOn(resolveExternalTaskName),
                    )
                }
                taskName
            }
            tasks.registerTask {
                for (name in taskDependencies) {
                    val _ = dependOn(name)
                }
                for (it in taskDescription.dependsOn) {
                    val _ = dependOn(TaskFromPlugin.Name(it))
                }
                TaskFromPlugin(
                    module = module,
                    description = taskDescription,
                    buildOutputRoot = context.buildOutputRoot,
                    terminal = context.terminal,
                    pluginTaskProcesses = pluginTaskProcesses,
                    incrementalCache = context.incrementalCache,
                    compilationResults = buildMap {
                        for (request in taskDescription.requestedCompilationArtifacts.filter { it.existsInModule }) {
                            val compilation = Compilation(request.from, Platform.JVM)
                            this[request.node] = when (request.node.kind) {
                                ShadowCompilationArtifactKind.Jar ->
                                    TaskFromPlugin.CompilationArtifactDependency.Jar(
                                        dependOn(JvmClassesJarTask.Name(compilation)),
                                    )
                                ShadowCompilationArtifactKind.Classes ->
                                    TaskFromPlugin.CompilationArtifactDependency.Classes(
                                        dependOn(JvmMergedClassesTask.Name(compilation))
                                    )
                            }
                        }
                    },
                    runtimeClasspathDependency = dependOn(taskDescription.runtimeClasspathTaskName),
                )
            }
        }
    }
}
