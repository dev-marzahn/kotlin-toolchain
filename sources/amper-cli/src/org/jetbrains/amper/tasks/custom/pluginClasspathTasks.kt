package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.project.PublishedPluginLibraries
import org.jetbrains.amper.cli.project.repositoriesForLibrariesOf
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.LocalPluginModule
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspath
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspathTask

internal fun ProjectTasksBuilder.setupPublishedPluginClasspaths() {
    val libraries = PublishedPluginLibraries(model, context.mavenResolver)
    for (plugin in model.amperPlugins) {
        val published = plugin.source as? PublishedPluginJar ?: continue
        tasks.registerTask {
            ResolvePublishedPluginTask(ResolvePublishedPluginTask.Name(plugin.id), published, libraries)
        }
    }
}

internal val TaskFromPluginDescription.runtimeClasspathTaskName: TaskName<JvmRuntimeClasspath>
    get() = when (val source = codeSource) {
        is LocalPluginModule -> JvmRuntimeClasspathTask.Name(Compilation(source.module, Platform.JVM))
        is PublishedPluginJar -> ResolvePublishedPluginTask.Name(pluginId)
    }

internal fun Model.repositoriesForLibrariesOf(task: TaskFromPluginDescription): List<ResolutionRepository> =
    when (val source = task.codeSource) {
        is LocalPluginModule -> task.enabledIn.mavenResolveRepositories
        is PublishedPluginJar -> repositoriesForLibrariesOf(source)
    }
