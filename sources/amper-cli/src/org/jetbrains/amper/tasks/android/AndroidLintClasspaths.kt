package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.android.lint.LintLibrary
import org.jetbrains.amper.dependency.resolution.DependencyNode
import org.jetbrains.amper.dependency.resolution.MavenDependency
import org.jetbrains.amper.dependency.resolution.MavenDependencyNode
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.dependency.resolution.distinctBfsSequence
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.doResolveExternalDependencies
import org.jetbrains.amper.tasks.getModuleDependencies
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension

internal class AndroidLintClasspaths(
    private val moduleDependencies: ModuleDependencies,
    private val mavenResolver: CliReportingMavenResolver,
) {
    private val compileModules = modulesInScope(ResolutionScope.COMPILE)
    private val runtimeModules = modulesInScope(ResolutionScope.RUNTIME)

    val modules: Set<AmperModule> = compileModules + runtimeModules

    context(_: ProblemReporter)
    suspend fun resolve(dependenciesResult: List<TaskResult>): Resolved {
        val jars = dependenciesResult.filterIsInstance<JvmClassesJarTask.Result>().associateBy { it.module }
        val external = mavenResolver.doResolveExternalDependencies(Platform.ANDROID, isTest = false, moduleDependencies)
        return Resolved(
            compile = compileModules.map { jars.getValue(it).toLibrary() } +
                    external.compileDependenciesRootNode.toLibraries(),
            runtime = runtimeModules.map { jars.getValue(it).toLibrary() } +
                    external.runtimeDependenciesRootNode?.toLibraries().orEmpty(),
        )
    }

    private fun modulesInScope(scope: ResolutionScope): Set<AmperModule> =
        moduleDependencies.getModuleDependencies(isTest = false, Platform.ANDROID, scope).toSet()

    class Resolved(val compile: List<LintLibrary>, val runtime: List<LintLibrary>)
}

private fun JvmClassesJarTask.Result.toLibrary(): LintLibrary =
    LintLibrary.Jar(":${module.userReadableName}:unspecified", jarPath)

private suspend fun DependencyNode.toLibraries(): List<LintLibrary> = distinctBfsSequence()
    .filterIsInstance<MavenDependencyNode>()
    .toList()
    .flatMap { node -> node.dependency.existingFiles().map { it.toLibrary(node.dependency.coordinatesForLint()) } }
    .distinct()

private fun MavenDependency.existingFiles(): List<Path> = files().mapNotNull { it.resolvedPath }.filter { it.exists() }

private fun MavenDependency.coordinatesForLint(): String = with(coordinates) {
    listOfNotNull(groupId, artifactId, version, classifier).joinToString(":")
}

private suspend fun Path.toLibrary(coordinates: String): LintLibrary {
    if (extension != "aar") return LintLibrary.Jar(coordinates, this)
    val aar = extractAars(listOf(this)).single()
    return LintLibrary.ExtractedAar(coordinates, aar.directory, aar.classesJars)
}
