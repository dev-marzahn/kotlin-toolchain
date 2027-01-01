package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.LocalPluginModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.toRepository
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.run.ToolingArtifactsDownloader
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspath
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspathTask

internal fun ProjectTasksBuilder.setupPublishedPluginClasspaths() {
    val repositoriesOfProject = model.modules.flatMap { it.mavenResolveRepositories }
    for (plugin in model.amperPlugins) {
        val published = plugin.source as? PublishedPluginJar ?: continue
        tasks.registerTask {
            ResolvePublishedPluginTask(
                taskName = ResolvePublishedPluginTask.Name(plugin.id),
                coordinates = published.coordinates,
                repositories = ([published.repository] + repositoriesOfProject).map { it.toRepository() }.distinct(),
                artifactsDownloader = ToolingArtifactsDownloader(context.userCacheRoot, context.incrementalCache),
            )
        }
    }
}

internal val TaskFromPluginDescription.runtimeClasspathTaskName: TaskName<JvmRuntimeClasspath>
    get() = when (val source = codeSource) {
        is LocalPluginModule -> JvmRuntimeClasspathTask.Name(Compilation(source.module, Platform.JVM))
        is PublishedPluginJar -> ResolvePublishedPluginTask.Name(pluginId)
    }
