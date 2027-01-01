package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ProjectTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.tasks.jvm.JvmRuntimeClasspath
import java.nio.file.Path

internal class ResolvePublishedPluginTask(
    override val taskName: Name,
    private val plugin: PublishedPluginJar,
    private val mavenResolver: CliReportingMavenResolver,
) : Task<ResolvePublishedPluginTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(_: TaskGraphExecutionContext)
    override suspend fun run(): Result =
        Result(ExtraClasspath.EXTENSIBILITY_API.findJarsInDistribution() + mavenResolver.resolvePublishedPlugin(plugin))

    class Result(override val jvmRuntimeClasspath: List<Path>) : JvmRuntimeClasspath

    class Name(pluginId: PluginData.Id) : ProjectTaskName<Result>(
        internalName = "resolvePublishedPlugin@${pluginId.value}",
        operationMoniker = "resolving the plugin ${pluginId.value}",
    )
}
