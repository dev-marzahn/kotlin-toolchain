package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ModuleTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.plugins.published.PublishedPlugin
import org.jetbrains.amper.plugins.published.writeForJar
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.anyErrorsReported
import org.jetbrains.amper.problems.reporting.plus
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively

internal class DescribePublishedPluginTask(
    private val projectContext: AmperProjectContext,
    private val module: AmperModule,
    private val taskOutputRoot: TaskOutputRoot,
    private val incrementalCache: IncrementalCache,
    private val preProcessedPlugins: TaskDependency<PreProcessAmperPluginsTask.Result>,
) : Task<DescribePublishedPluginTask.Result> {
    override val taskName = Name(module)

    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val plugin = pluginWithoutProblems()
        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = mapOf("plugin" to plugin.toString()),
            inputFiles = [],
        ) {
            taskOutputRoot.path.deleteRecursively()
            plugin.writeForJar(taskOutputRoot.path.createDirectories(), AmperBuild.mavenVersion)
            IncrementalCache.ExecutionResult(outputFiles = [taskOutputRoot.path])
        }
        return Result(taskOutputRoot.path)
    }

    context(executionContext: TaskGraphExecutionContext)
    private fun pluginWithoutProblems(): PublishedPlugin {
        val pluginData = preProcessedPlugins.result.of(module).pluginData
        val collecting = CollectingProblemReporter()
        val plugin = context(collecting + executionContext) {
            projectContext.pluginForOtherProjects(module, pluginData)
        }
        if (collecting.anyErrorsReported) {
            userReadableError("The plugin `${pluginData.id.value}` can't be published, see the errors above.")
        }
        return plugin
    }

    class Result(val jarContentRoot: Path) : TaskResult

    class Name(module: AmperModule) : ModuleTaskName<Result>(
        module = module,
        internalName = "describePublishedPlugin",
        operationMoniker = "describing the plugin for other projects",
    )
}
