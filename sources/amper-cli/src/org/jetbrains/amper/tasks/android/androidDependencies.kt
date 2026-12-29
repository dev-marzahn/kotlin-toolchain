package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.amper.android.packaging.AndroidPackagingException
import org.jetbrains.amper.android.packaging.DesugaredLibrary
import org.jetbrains.amper.android.packaging.ExtractedAar
import org.jetbrains.amper.android.packaging.LibraryArtifactCache
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.extract.extractFileToLocation
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

internal class ExternalAndroidLibraries(val archives: List<Path>, val jars: List<Path>, val aars: List<ExtractedAar>) {
    val classesJars: List<Path> = jars + aars.flatMap { it.classesJars }
}

internal fun List<TaskResult>.externalLibraryArchives(): List<Path> =
    filterIsInstance<ResolveExternalDependenciesTask.Result>().flatMap { it.runtimeClasspath }.distinct()

internal suspend fun List<TaskResult>.externalAndroidLibraries(): ExternalAndroidLibraries {
    val archives = externalLibraryArchives()
    return ExternalAndroidLibraries(
        archives = archives,
        jars = archives.filter { it.extension == "jar" },
        aars = extractAars(archives),
    )
}

internal suspend fun extractAars(archives: List<Path>): List<ExtractedAar> = coroutineScope {
    archives
        .filter { it.extension == "aar" }
        .map { archive ->
            async {
                val directory = archive.parent / archive.nameWithoutExtension
                extractFileToLocation(archive, directory)
                ExtractedAar(name = archive.nameWithoutExtension, archive = archive, directory = directory)
            }
        }
        .awaitAll()
}

internal fun List<TaskResult>.compiledModules(): List<JvmCompileTask.Result> = filterIsInstance<JvmCompileTask.Result>()

internal fun List<TaskResult>.androidJar(): Path =
    requireSingleDependency<GetAndroidPlatformJarTask.Result>().compileClasspath.single()

internal fun List<TaskResult>.androidBuildTools(): Path =
    requireSingleDependency<GetAndroidPlatformFileFromPackageTask.Result>().outputs.single()

internal fun List<TaskResult>.desugaredLibrary(): DesugaredLibrary? =
    filterIsInstance<ResolveDesugaredLibraryTask.Result>().singleOrNull()?.library

internal fun androidLibraryArtifacts(userCacheRoot: AmperUserCacheRoot) =
    LibraryArtifactCache(userCacheRoot.path / "android-library-artifacts")

internal inline fun <R> reportingPackagingErrors(block: () -> R): R = try {
    block()
} catch (e: AndroidPackagingException) {
    userReadableError(message = e.message.orEmpty(), cause = e)
}
