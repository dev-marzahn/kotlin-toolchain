package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.DependencyNode
import org.jetbrains.amper.dependency.resolution.MavenDependencyConstraintNode
import org.jetbrains.amper.dependency.resolution.MavenDependencyNode
import org.jetbrains.amper.dependency.resolution.group
import org.jetbrains.amper.dependency.resolution.module
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.LocalModuleDependency
import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.MavenDependency
import org.jetbrains.amper.frontend.Notation
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencyNode
import org.jetbrains.amper.frontend.dr.resolver.mavenCoordinates
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.doResolveExternalDependencies

internal class AndroidForbiddenDependenciesTask(
    override val taskName: Name,
    private val variant: AndroidVariant,
    private val moduleDependencies: ModuleDependencies,
    userCacheRoot: AmperUserCacheRoot,
    incrementalCache: IncrementalCache,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val mavenResolver = CliReportingMavenResolver(userCacheRoot, incrementalCache)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): EmptyTaskResult {
        if (variant.forbiddenDependencies.isNotEmpty()) refuseForbiddenDependencies()
        return EmptyTaskResult
    }

    context(_: ProblemReporter)
    private suspend fun refuseForbiddenDependencies() {
        val paths = resolveRuntimeDependencies().shortestPaths().toList()
        val found = variant.forbiddenDependencies.map { it.toForbiddenDependency() }.mapNotNull { forbidden ->
            paths.find { forbidden.matches(it.target) }?.let { "  - ${forbidden.name}: ${it.describe()}" }
        }
        if (found.isEmpty()) return
        userReadableError(
            "The variant '${variant.name}' of the module '${moduleDependencies.module.userReadableName}' " +
                    "has dependencies that its 'forbiddenDependencies' name:\n" + found.joinToString("\n")
        )
    }

    context(_: ProblemReporter)
    private suspend fun resolveRuntimeDependencies(): DependencyNode = checkNotNull(
        mavenResolver.doResolveExternalDependencies(Platform.ANDROID, isTest = false, moduleDependencies)
            .runtimeDependenciesRootNode
    ) { "No runtime dependencies are resolved for Android" }

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "checkForbiddenDependencies",
        operationMoniker = "checking for forbidden dependencies",
    )
}

private class DependencyPath(val target: DependencyNode, private val requestedBy: DependencyPath?) {
    fun describe(): String = generateSequence(this) { it.requestedBy }
        .mapNotNull { it.target.readableName() }
        .toList()
        .asReversed()
        .joinToString(" -> ")
}

private fun DependencyNode.shortestPaths(): Sequence<DependencyPath> = sequence {
    val pending = ArrayDeque([DependencyPath(this@shortestPaths, requestedBy = null)])
    val visited = mutableSetOf<DependencyNode>()
    while (pending.isNotEmpty()) {
        val path = pending.removeFirst()
        if (visited.add(path.target)) {
            yield(path)
            pending += path.target.children.map { DependencyPath(it, requestedBy = path) }
        }
    }
}

private fun DependencyNode.readableName(): String? = when (this) {
    is ModuleDependencyNode -> moduleName
    is MavenDependencyNode -> mavenCoordinates().toString()
    else -> null
}

private class ForbiddenDependency(val name: String, val matches: (DependencyNode) -> Boolean)

private fun Notation.toForbiddenDependency(): ForbiddenDependency = when (this) {
    is LocalModuleDependency -> ForbiddenDependency(module.userReadableName) { node ->
        node is ModuleDependencyNode && node.notation?.module == module
    }
    is MavenDependency -> ForbiddenDependency("${coordinates.groupId}:${coordinates.artifactId}") { node ->
        node is MavenDependencyNode && (node.isLibrary(coordinates) || node.isPlatformModuleOf(coordinates))
    }
    else -> error("Not a dependency that can be forbidden: $this")
}

private fun MavenDependencyNode.isLibrary(library: MavenCoordinates): Boolean =
    group == library.groupId && module == library.artifactId

private val platformModuleSuffixes = ["-android", "-jvm"]

private fun MavenDependencyNode.isPlatformModuleOf(library: MavenCoordinates): Boolean =
    group == library.groupId &&
            platformModuleSuffixes.any { module == library.artifactId + it } &&
            children.any { it.constrains(library) }

private fun DependencyNode.constrains(library: MavenCoordinates): Boolean =
    this is MavenDependencyConstraintNode && group == library.groupId && module == library.artifactId
