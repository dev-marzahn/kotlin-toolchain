package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Semaphore
import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.run.ToolingArtifactsDownloader
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ProvideKotlinCompilerRuntimeTask
import org.jetbrains.amper.tasks.dependencyJarTaskNameFor
import org.jetbrains.amper.tasks.jvm.JvmCompileTask

private const val MAX_LINT_PROCESSES = 2

internal fun ProjectTasksBuilder.setupAndroidLintTasks() {
    val mavenResolver = CliReportingMavenResolver(context.userCacheRoot, context.incrementalCache)
    val processSlots = Semaphore(MAX_LINT_PROCESSES)
    val lintedModules = allModules().alsoPlatforms(Platform.ANDROID).filterModuleType { it != ProductType.ANDROID_TEST }
    lintedModules.withEach {
        tasks.registerTask {
            ProvideAndroidLintTask(
                taskName = ProvideAndroidLintTask.Name(Compilation(module, platform)),
                module = module,
                artifactsDownloader = ToolingArtifactsDownloader(context.userCacheRoot, context.incrementalCache),
                androidSdkHome = context.androidHomeRoot.path,
                compilerRuntime = dependOn(ProvideKotlinCompilerRuntimeTask.Name),
            )
        }
    }
    lintedModules.alsoAndroidVariants().withEach {
        val compilation = Compilation(module, platform, isTest = false, variant)
        val taskName = AndroidLintTask.Name(compilation)
        val app = module.androidVariants.find { it.name == variant.name }?.let { AndroidApp(module, it) }
        val classpaths = AndroidLintClasspaths(moduleDependencies, mavenResolver)
        tasks.registerTask {
            AndroidLintTask(
                taskName = taskName,
                variant = variant,
                target = if (app == null) {
                    LintedAndroidLibrary(module)
                } else {
                    LintedAndroidApp(app, resources = dependOn(AndroidResourcesTask.Name(compilation)))
                },
                classpaths = classpaths,
                buildOutputRoot = context.buildOutputRoot,
                taskOutputRoot = context.getTaskOutputPath(taskName),
                processSlots = processSlots,
                lintDependency = dependOn(ProvideAndroidLintTask.Name(Compilation(module, platform))),
                platformJar = dependOn(GetAndroidPlatformJarTask.Name(Compilation(module, platform))),
                compile = dependOn(JvmCompileTask.Name(compilation)),
                moduleJars = classpaths.modules.map { dependOn(dependencyJarTaskNameFor(it, platform, buildType)) },
            )
        }
    }
}
