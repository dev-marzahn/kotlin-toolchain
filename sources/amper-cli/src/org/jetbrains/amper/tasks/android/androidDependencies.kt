/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.android.packaging.AndroidPackagingException
import org.jetbrains.amper.android.packaging.ExtractedAar
import org.jetbrains.amper.android.packaging.LibraryArtifactCache
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.extract.extractFileToLocation
import org.jetbrains.amper.dependency.resolution.DependencyNode
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.doResolveExternalDependencies
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal class ExternalAndroidLibraries(val archives: List<Path>, val jars: List<Path>, val aars: List<ExtractedAar>) {
    val classesJars: List<Path> = jars + aars.flatMap { it.classesJars }
}

internal class RuntimeLibraries(
    private val resolved: TaskDependency<ResolveExternalDependenciesTask.Result>,
    private val resolvedForHostApp: TaskDependency<ResolveExternalDependenciesTask.Result>?,
) {
    context(_: TaskGraphExecutionContext)
    val inHostApp: List<Path>
        get() = resolvedForHostApp?.result?.runtimeClasspath.orEmpty().distinct()

    context(_: TaskGraphExecutionContext)
    val toPackage: List<Path>
        get() {
            val notToPackage = inHostApp.toSet()
            return resolved.result.runtimeClasspath.distinct().filterNot { it in notToPackage }
        }
}

internal suspend fun androidLibraries(archives: List<Path>) = ExternalAndroidLibraries(
    archives = archives,
    jars = archives.filter { it.extension == "jar" },
    aars = extractAars(archives),
)

context(_: ProblemReporter)
internal suspend fun CliReportingMavenResolver.resolveAndroidRuntimeDependencies(
    moduleDependencies: ModuleDependencies,
): DependencyNode = checkNotNull(
    doResolveExternalDependencies(Platform.ANDROID, isTest = false, moduleDependencies).runtimeDependenciesRootNode
) { "No runtime dependencies are resolved for Android" }

internal suspend fun extractAars(archives: List<Path>): List<ExtractedAar> = coroutineScope {
    archives
        .filter { it.extension == "aar" }
        .map { archive -> async { extractAar(archive) } }
        .awaitAll()
}

private suspend fun extractAar(archive: Path): ExtractedAar {
    val directory = archive.parent / archive.nameWithoutExtension
    val stampFile = archive.resolveSibling("${archive.name}.stamp")
    val stamp = "${archive.fileSize()} ${archive.getLastModifiedTime().toMillis()}"
    val isUnchanged = directory.exists() && stampFile.exists() && stampFile.readText() == stamp
    if (!isUnchanged) {
        extractFileToLocation(archive, directory)
        stampFile.writeText(stamp)
    }
    return ExtractedAar(name = archive.nameWithoutExtension, archive = archive, directory = directory)
}

internal val GetAndroidPlatformJarTask.Result.androidJar: Path
    get() = compileClasspath.single()

internal val GetAndroidPlatformFileFromPackageTask.Result.packageDirectory: Path
    get() = outputs.single()

internal fun androidLibraryArtifacts(userCacheRoot: AmperUserCacheRoot) =
    LibraryArtifactCache(userCacheRoot.path / "android-library-artifacts")

internal inline fun <R> reportingPackagingErrors(block: () -> R): R = try {
    block()
} catch (e: AndroidPackagingException) {
    userReadableError(message = e.message.orEmpty(), cause = e)
}
