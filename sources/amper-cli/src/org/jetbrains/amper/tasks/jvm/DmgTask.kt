package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.DesktopPackagingException
import org.jetbrains.amper.desktop.packaging.macos.MacosSettings
import org.jetbrains.amper.desktop.packaging.macos.buildDmg
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.PackageTask
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.DesktopAppMacosSettings
import org.jetbrains.amper.frontend.schema.DesktopAppSettings
import org.jetbrains.amper.frontend.schema.effectiveName
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.jvm.getEffectiveJvmMainClass
import org.jetbrains.amper.stdlib.io.path.clean
import org.jetbrains.amper.tasks.PackageTaskResult
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.custom.readAppVersion
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path

internal class DmgTask(
    override val taskName: Name,
    override val module: AmperModule,
    private val desktopApp: DesktopAppSettings,
    private val appVersionFile: Path?,
    private val taskOutputRoot: TaskOutputRoot,
    private val incrementalCache: IncrementalCache,
    private val mainJar: TaskDependency<JvmClassesJarTask.Result>,
    private val runtimeClasspath: TaskDependency<JvmRuntimeClasspathTask.Result>,
    private val jdkDependency: TaskDependency<ProvideJdkTask.Result>,
) : PackageTask<DmgTask.Result> {

    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    override val platform: Platform
        get() = Platform.JVM

    override val buildType: BuildType
        get() = BuildType.Release

    override val format: PackageTask.Format
        get() = PackageTask.Format.Dmg

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val app = desktopApp.toPackagedApp(
            mainJar = mainJar.result.jarPath,
            classpath = runtimeClasspath.result.jvmRuntimeClasspath,
        )
        val macosSettings = desktopApp.macos.toPackagedSettings()
        val jdkHome = jdkDependency.result.jdk.homeDir

        val dmg = try {
            incrementalCache.executeForDmg(taskName.id.value, app, macosSettings, jdkHome) {
                taskOutputRoot.path.clean()
                buildDmg(app, macosSettings, jdkHome, taskOutputRoot.path)
            }
        } catch (e: DesktopPackagingException) {
            userReadableError("Cannot package module '${module.userReadableName}' as a DMG: ${e.message}", cause = e)
        }
        return Result(dmg)
    }

    private fun DesktopAppSettings.toPackagedApp(mainJar: Path, classpath: List<Path>) = DesktopApp(
        name = effectiveName(module),
        version = readAppVersion(appVersionFile).desktopVersion ?: version,
        mainJar = mainJar,
        dependencyJars = classpath - mainJar,
        mainClass = module.fragments.filter { !it.isTest }.getEffectiveJvmMainClass(),
        jvmArgs = jvmArgs.map { it.value },
        jdkModules = jdkModules.map { it.value },
        appResources = appResources,
    )

    private fun DesktopAppMacosSettings.toPackagedSettings() = MacosSettings(
        bundleId = checkNotNull(bundleId) { "A module without a bundle ID doesn't pass the checks of its model" },
        icon = icon,
    )

    class Result(dmg: Path) : PackageTaskResult {
        override val packagePaths: List<Path> = [dmg]
    }

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "dmg",
        operationMoniker = "packaging DMG",
    )
}
