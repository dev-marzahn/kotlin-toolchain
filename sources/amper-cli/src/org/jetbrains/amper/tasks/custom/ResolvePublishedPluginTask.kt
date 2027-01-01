package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ProjectTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.dr.resolver.toDrMavenCoordinates
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.run.ToolingArtifactsDownloader
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspath
import java.nio.file.Path

internal class ResolvePublishedPluginTask(
    override val taskName: Name,
    private val coordinates: MavenCoordinates,
    private val repositories: List<Repository>,
    private val artifactsDownloader: ToolingArtifactsDownloader,
) : Task<ResolvePublishedPluginTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val pluginWithLibraries = artifactsDownloader.downloadToolingArtifacts(
            resolveSourceMoniker = "the plugin $coordinates",
            coordinates = [coordinates.toDrMavenCoordinates()],
            repositories = repositories,
        )
        return Result(ExtraClasspath.EXTENSIBILITY_API.findJarsInDistribution() + pluginWithLibraries)
    }

    class Result(override val jvmRuntimeClasspath: List<Path>) : JvmRuntimeClasspath

    class Name(pluginId: PluginData.Id) : ProjectTaskName<Result>(
        internalName = "resolvePublishedPlugin@${pluginId.value}",
        operationMoniker = "resolving the plugin ${pluginId.value}",
    )
}
