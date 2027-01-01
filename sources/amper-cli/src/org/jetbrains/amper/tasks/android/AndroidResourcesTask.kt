/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.amper.android.packaging.Aapt2
import org.jetbrains.amper.android.packaging.AarMetadata
import org.jetbrains.amper.android.packaging.AndroidAppVersion
import org.jetbrains.amper.android.packaging.AppManifests
import org.jetbrains.amper.android.packaging.ExtractedAar
import org.jetbrains.amper.android.packaging.LibraryManifest
import org.jetbrains.amper.android.packaging.LinkedResources
import org.jetbrains.amper.android.packaging.ResourceFormat
import org.jetbrains.amper.android.packaging.ResourceLinkRequest
import org.jetbrains.amper.android.packaging.checkAarMetadata
import org.jetbrains.amper.android.packaging.deviceTestAppManifests
import org.jetbrains.amper.android.packaging.mergeManifests
import org.jetbrains.amper.android.packaging.writeGoogleServicesResources
import org.jetbrains.amper.android.packaging.writeLibraryManifest
import org.jetbrains.amper.android.packaging.writeRClasses
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.ClasspathElementType
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.custom.readAppVersion
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.pathString
import kotlin.io.path.writeText

internal class AndroidResourcesTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val appVersionFile: Path?,
    private val androidModuleDependencies: List<AmperModule>,
    private val incrementalCache: IncrementalCache,
    private val userCacheRoot: AmperUserCacheRoot,
    private val taskOutputRoot: TaskOutputRoot,
    private val buildTools: TaskDependency<GetAndroidPlatformFileFromPackageTask.Result>,
    private val platformJar: TaskDependency<GetAndroidPlatformJarTask.Result>,
    private val libraries: RuntimeLibraries,
) : Task<AndroidResourcesTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    private val googleServicesResources: Path?
        get() = (taskOutputRoot.path / "google-services-res").takeIf { app.googleServicesConfiguration.exists() }

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val androidJar = platformJar.result.androidJar
        val buildTools = buildTools.result.packageDirectory
        val librariesToPackage = libraries.toPackage
        val librariesInHostApp = libraries.inHostApp
        val linkedResources = LinkedResources(taskOutputRoot.path)
        val rClasses = taskOutputRoot.path / "R.jar"
        val mergedManifest = taskOutputRoot.path / "AndroidManifest.xml"
        val manifestOrigins = taskOutputRoot.path / "manifest-origins.txt"
        val version = app.versionWith(readAppVersion(appVersionFile))

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues + mapOf(
                "identity" to app.identity.toString(),
                "version" to version.toString(),
                "buildTools" to buildTools.pathString,
                "modules" to androidModuleDependencies.joinToString { it.requirementsForCache() },
                "deviceTestManifest" to app.deviceTestManifest.orEmpty(),
                "librariesInHostApp" to librariesInHostApp.joinToString { it.pathString },
                "desugaringEnabled" to app.processApp.settings.desugaring.enabled.toString(),
            ),
            inputFiles = librariesToPackage + librariesInHostApp +
                    listOf(androidJar, app.googleServicesConfiguration) +
                    app.foldersByDecreasingPriority.flatMap { [it.manifest, it.androidResources] },
        ) {
            taskOutputRoot.path.deleteRecursively()
            taskOutputRoot.path.createDirectories()
            val aars = extractAars(librariesToPackage)
            val linkedAars = aars + extractAars(librariesInHostApp)
            reportingPackagingErrors {
                checkRequirements(linkedAars)
                mergeManifests(version, aars, mergedManifest, manifestOrigins)
                val appResources = appResourceDirectories()
                linkResources(Aapt2(buildTools), androidJar, buildTools, mergedManifest, linkedAars, appResources, linkedResources)
                writeRClasses(app.identity.namespace, appResources, linkedResources.symbols, aars, rClasses)
            }
            IncrementalCache.ExecutionResult([taskOutputRoot.path])
        }
        return Result(linkedResources, rClasses, mergedManifest, manifestOrigins, googleServicesResources)
    }

    private fun checkRequirements(aars: List<ExtractedAar>) = checkAarMetadata(
        libraries = aars.mapNotNull { aar -> aar.metadata?.let { AarMetadata.read(aar.name, it) } } +
                androidModuleDependencies.map { it.requirements() },
        compileSdk = app.settings.compileSdk.apiLevel.versionNumber,
        desugaringEnabled = app.processApp.settings.desugaring.enabled,
    )

    private fun mergeManifests(
        version: AndroidAppVersion,
        aars: List<ExtractedAar>,
        output: Path,
        originsOfOutput: Path,
    ) {
        mergeManifests(
            app = app.identity,
            version = version,
            appManifests = appManifests(),
            libraryManifests = moduleManifests() + aars.map { LibraryManifest(it.name, it.manifest) },
            output = output,
            originsOfOutput = originsOfOutput,
        )
    }

    private fun appManifests(): AppManifests {
        val moduleManifest = app.folders.manifest
        val deviceTestManifest = app.deviceTestManifest
            ?: return AppManifests(main = moduleManifest, overlay = app.variantFolders?.manifest?.takeIf { it.exists() })
        val generatedManifest = taskOutputRoot.path / "device-test-manifest.xml"
        generatedManifest.writeText(deviceTestManifest)
        return deviceTestAppManifests(generatedManifest, moduleManifest.takeIf { it.exists() })
    }

    private fun moduleManifests(): List<LibraryManifest> = androidModuleDependencies.map { module ->
        val settings = module.androidMainFragment().settings.android
        val manifest = taskOutputRoot.path / "module-manifests" / "${module.userReadableName}.xml"
        writeLibraryManifest(settings.effectiveNamespace(module), settings.minSdk.versionNumber, manifest)
        LibraryManifest(module.userReadableName, manifest)
    }

    private fun appResourceDirectories(): List<Path> {
        val directories = app.foldersByDecreasingPriority.asReversed()
            .map { it.androidResources }
            .filter { it.isDirectory() }
        val googleServicesResources = googleServicesResources ?: return directories
        writeGoogleServicesResources(app.googleServicesConfiguration, app.identity.applicationId, googleServicesResources)
        return [googleServicesResources] + directories
    }

    private suspend fun linkResources(
        aapt2: Aapt2,
        androidJar: Path,
        buildTools: Path,
        manifest: Path,
        aars: List<ExtractedAar>,
        appResources: List<Path>,
        outputs: LinkedResources,
    ) {
        val libraryResources = compileLibraryResources(aapt2, buildTools, aars)
        val compiledAppResources = appResources.map { directory ->
            (taskOutputRoot.path / "${directory.fileName}.zip").also { aapt2.compile(directory, it) }
        }
        val request = ResourceLinkRequest(
            manifest = manifest,
            compiledResourcesByIncreasingPriority = libraryResources.asReversed() + compiledAppResources,
            format = if (app.variant.buildType == BuildType.Debug) ResourceFormat.Binary else ResourceFormat.Proto,
            outputs = outputs,
        )
        aapt2.link(androidJar, request)
    }

    private suspend fun compileLibraryResources(aapt2: Aapt2, buildTools: Path, aars: List<ExtractedAar>): List<Path> {
        val cache = androidLibraryArtifacts(userCacheRoot)
        return coroutineScope {
            aars.mapNotNull { aar ->
                aar.resources?.let { resources ->
                    async {
                        cache.getOrCreate("resources", [aar.archive], [buildTools.pathString]) { aapt2.compile(resources, it) }
                    }
                }
            }.awaitAll()
        }
    }

    class Result(
        val linkedResources: LinkedResources,
        val rClasses: Path,
        val mergedManifest: Path,
        val manifestOrigins: Path,
        val googleServicesResources: Path?,
    ) : TaskResult, ClasspathProvider {
        override val compileClasspath: List<Path>
            get() = [rClasses]
        override val classpathElementType: ClasspathElementType
            get() = ClasspathElementType.LocallyCompiledClasses
    }

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "prepare",
        operationMoniker = "processing Android resources",
    )
}

private fun AmperModule.requirements(): AarMetadata = AarMetadata(
    libraryName = userReadableName,
    minCompileSdk = null,
    requiresDesugaring = androidMainFragment().settings.android.desugaring.enabled,
)

private fun AmperModule.requirementsForCache(): String {
    val settings = androidMainFragment().settings.android
    return "$userReadableName:${settings.effectiveNamespace(this)}:${settings.minSdk}:${settings.desugaring.enabled}"
}
