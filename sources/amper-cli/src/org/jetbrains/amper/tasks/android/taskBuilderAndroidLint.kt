package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Semaphore
import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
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
        tasks.registerTask(
            task = ProvideAndroidLintTask(
                taskName = ProvideAndroidLintTask.Name(Compilation(module, platform)),
                module = module,
                mavenResolver = mavenResolver,
                incrementalCache = context.incrementalCache,
                androidSdkHome = context.androidHomeRoot.path,
            ),
            dependsOn = ProvideKotlinCompilerRuntimeTask.Name,
        )
    }
    lintedModules.alsoAndroidVariants().withEach {
        val compilation = Compilation(module, platform, isTest = false, variant)
        val taskName = AndroidLintTask.Name(compilation)
        val app = module.androidVariants.find { it.name == variant.name }?.let { AndroidApp(module, it) }
        val classpaths = AndroidLintClasspaths(moduleDependencies, mavenResolver)
        tasks.registerTask(
            task = AndroidLintTask(
                taskName = taskName,
                variant = variant,
                target = if (app == null) LintedAndroidLibrary(module) else LintedAndroidApp(app),
                classpaths = classpaths,
                buildOutputRoot = context.buildOutputRoot,
                taskOutputRoot = context.getTaskOutputPath(taskName),
                processSlots = processSlots,
            ),
            dependsOn = buildList {
                add(ProvideAndroidLintTask.Name(Compilation(module, platform)))
                add(GetAndroidPlatformJarTask.Name(Compilation(module, platform)))
                add(JvmCompileTask.Name(compilation))
                if (app != null) add(AndroidResourcesTask.Name(compilation))
                addAll(classpaths.modules.map { dependencyJarTaskNameFor(it, platform, buildType) })
            },
        )
    }
}
