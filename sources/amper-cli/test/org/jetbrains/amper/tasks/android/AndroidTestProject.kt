package org.jetbrains.amper.tasks.android

import com.github.ajalt.mordant.terminal.Terminal
import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.context.ProjectCliContext
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.engine.DefaultTaskGraphExecutionUtils
import org.jetbrains.amper.engine.MapDependencyResultProvider
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.events.sink.OperationEventSink
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.tasks.AllRunSettings
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.test.Dirs
import org.jetbrains.amper.test.logs.LogFileExtension
import org.slf4j.MDC
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.io.path.writeText
import kotlin.test.assertEquals

internal class AndroidTestProject(private val rootDir: Path) {
    fun write(path: String, content: String) {
        (rootDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    suspend fun modules(pluginData: List<PluginData> = []): List<AmperModule> =
        with(CollectingProblemReporter()) { readModel(projectContext(), pluginData) }.modules

    suspend fun backend(
        pluginData: List<PluginData> = [],
        fetchedPlugins: List<FetchedPlugin> = [],
    ): AmperBackend {
        val problemReporter = CollectingProblemReporter()
        val projectContext = problemReporter.projectContext()
        val cliContext = ProjectCliContext(
            commandName = "variants-test",
            userCacheRoot = AmperUserCacheRoot(Dirs.userCacheRoot),
            terminal = Terminal(),
            problemReporter = problemReporter,
            projectContext = projectContext,
        )
        cliContext.currentLogsRoot.telemetryPath.createDirectories()
        return AmperBackend(
            context = cliContext,
            model = problemReporter.readModel(projectContext, pluginData, fetchedPlugins),
            runSettings = AllRunSettings(),
            globalEventSink = NoopEventSink,
        )
    }

    private fun CollectingProblemReporter.projectContext(): AmperProjectContext = checkNotNull(
        AmperProjectContext.create(rootDir = rootDir, buildDir = (rootDir / "build").createDirectories())
    )

    private suspend fun CollectingProblemReporter.readModel(
        projectContext: AmperProjectContext,
        pluginData: List<PluginData> = [],
        fetchedPlugins: List<FetchedPlugin> = [],
    ): Model {
        val model = projectContext.readProjectModel(pluginData, mavenPluginXmls = [], fetchedPlugins = fetchedPlugins)
        assertEquals([], problems.map { it.message })
        return model
    }
}

internal fun testExecutionContext(
    dependencyResults: Map<TaskId, TaskResult> = emptyMap(),
    eventSink: OperationEventSink = NoopEventSink,
) = TaskGraphExecutionContext(
    problemReporter = NoopProblemReporter,
    eventSink = eventSink,
    executionUtils = DefaultTaskGraphExecutionUtils(),
    dependencyResultProvider = MapDependencyResultProvider(dependencyResults),
)

internal inline fun <reified T : Any> loggedWarnings(): List<String> =
    Path(MDC.get(LogFileExtension.MDC_TEST_LOG_FILE_KEY)).readLines()
        .filter { " WARN " in it }
        .map { it.substringAfter(T::class.java.simpleName).trim() }

internal fun TaskGraph.withDependencies(root: TaskId): Set<TaskId> {
    val found = linkedSetOf(root)
    val pending = ArrayDeque(found)
    while (pending.isNotEmpty()) {
        pending += dependencies[pending.removeFirst()].orEmpty().filter(found::add)
    }
    return found
}
