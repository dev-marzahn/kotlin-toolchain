package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.dependency.resolution.MavenDependencyNode
import org.jetbrains.amper.dependency.resolution.distinctBfsSequence
import org.jetbrains.amper.dependency.resolution.group
import org.jetbrains.amper.dependency.resolution.module
import org.jetbrains.amper.dependency.resolution.resolvedVersion
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.tasks.EmptyTaskResult

internal class AndroidHostAppVersionsTask(
    override val taskName: Name,
    private val dependenciesOfTests: ModuleDependencies,
    private val dependenciesOfHostApp: ModuleDependencies,
    private val mavenResolver: CliReportingMavenResolver,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        val versionsInApp = runtimeVersions(dependenciesOfHostApp)
        val conflicts = runtimeVersions(dependenciesOfTests).mapNotNull { [library, versionInTests] ->
            versionsInApp[library]?.takeIf { it != versionInTests }?.let { versionInApp ->
                "  - $library: $versionInApp in the app, $versionInTests in the tests"
            }
        }
        if (conflicts.isNotEmpty()) {
            userReadableError(
                "The tests of the module '${dependenciesOfTests.module.userReadableName}' run inside the app " +
                        "'${dependenciesOfHostApp.module.userReadableName}', but need other versions of these " +
                        "libraries than the app has:\n" + conflicts.sorted().joinToString("\n") +
                        "\nAdd these libraries to the dependencies of the app with the version of the tests, " +
                        "or use the version of the app in the tests."
            )
        }
        return EmptyTaskResult
    }

    context(_: ProblemReporter)
    private suspend fun runtimeVersions(dependencies: ModuleDependencies): Map<String, String?> =
        mavenResolver.resolveAndroidRuntimeDependencies(dependencies)
            .distinctBfsSequence()
            .filterIsInstance<MavenDependencyNode>()
            .filterNot { it.isBom }
            .associate { "${it.group}:${it.module}" to it.resolvedVersion() }

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "checkVersionsInHostApp",
        operationMoniker = "comparing library versions with the tested app",
    )
}
