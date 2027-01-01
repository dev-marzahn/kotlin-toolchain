/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LocalPluginModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.isPublishingEnabled
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.jvm.JvmClassesTask
import org.jetbrains.amper.tasks.plugins.meta.BuildAmperPluginInfoTask
import org.jetbrains.amper.tasks.plugins.meta.DescribePublishedPluginTask
import org.jetbrains.amper.tasks.plugins.meta.PreProcessAmperPluginsTask
import org.jetbrains.amper.tasks.plugins.meta.PublishedPluginJarTask

fun ProjectTasksBuilder.setupAmperPluginTasks() {
    val allPluginModules = model.modules.filter { it.type == ProductType.JVM_AMPER_PLUGIN }
    if (allPluginModules.isEmpty()) return

    val registeredPluginModules = model.amperPlugins.mapNotNull { (it.source as? LocalPluginModule)?.module }.toSet()

    // We gather all the plugins in the project that are not registered in the `project.yaml`.
    // That means they are not included in the `preparePlugins` phase.
    val unregisteredPluginModules = allPluginModules.filter {
        it !in registeredPluginModules
    }

    val publishedPluginModules = allPluginModules.filter { it.isPublishingEnabled() }
    val pluginModulesToPreProcess = (unregisteredPluginModules + publishedPluginModules).distinct()

    if (pluginModulesToPreProcess.isNotEmpty()) {
        tasks.registerTask {
            PreProcessAmperPluginsTask(
                projectRoot = context.projectRoot,
                incrementalCache = context.incrementalCache,
                processRunner = context.processRunner,
                jdkProvider = context.jdkProvider,
                pluginModules = pluginModulesToPreProcess,
            )
        }
    }

    for (module in allPluginModules) {
        val isRegistered = module in registeredPluginModules
        tasks.registerTask {
            BuildAmperPluginInfoTask(
                projectContext = context.projectContext,
                module = module,
                isRegistered = isRegistered,
                preProcessDependency = if (!isRegistered) dependOn(PreProcessAmperPluginsTask.TaskName) else null,
            )
        }
    }

    publishedPluginModules.forEach(::setupPublishedPluginTasks)
}

private fun ProjectTasksBuilder.setupPublishedPluginTasks(module: AmperModule) {
    val describeTaskName = DescribePublishedPluginTask.Name(module)
    tasks.registerTask {
        val _ = dependOn(BuildAmperPluginInfoTask.Name(module))
        DescribePublishedPluginTask(
            projectContext = context.projectContext,
            module = module,
            taskOutputRoot = context.getTaskOutputPath(describeTaskName),
            incrementalCache = context.incrementalCache,
            preProcessedPlugins = dependOn(PreProcessAmperPluginsTask.TaskName),
        )
    }
    tasks.registerTask {
        PublishedPluginJarTask(
            module = module,
            taskOutputRoot = context.getTaskOutputPath(PublishedPluginJarTask.Name(module)),
            incrementalCache = context.incrementalCache,
            classes = dependOn(JvmClassesTask.Name(Compilation(module, Platform.JVM))),
            description = dependOn(describeTaskName),
        )
    }
}
