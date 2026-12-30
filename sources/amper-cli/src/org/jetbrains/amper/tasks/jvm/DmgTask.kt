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
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.requireSingleDependency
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
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path

internal class DmgTask(
    override val taskName: Name,
    override val module: AmperModule,
    private val desktopApp: DesktopAppSettings,
    private val taskOutputRoot: TaskOutputRoot,
    private val incrementalCache: IncrementalCache,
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
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val app = desktopApp.toPackagedApp(
            mainJar = dependenciesResult.requireSingleDependency<JvmClassesJarTask.Result>().jarPath,
            classpath = dependenciesResult.requireSingleDependency<JvmRuntimeClasspathTask.Result>().jvmRuntimeClasspath,
        )
        val macosSettings = desktopApp.macos.toPackagedSettings()
        val jdkHome = dependenciesResult.requireSingleDependency<ProvideJdkTask.Result>().jdk.homeDir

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
        version = version,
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
