package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Semaphore
import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ProvideKotlinCompilerRuntimeTask
import org.jetbrains.amper.tasks.TaskNameFactory
import org.jetbrains.amper.tasks.dependencyJarTaskNameFor
import org.jetbrains.amper.tasks.getTaskName

private const val MAX_LINT_PROCESSES = 2

private enum class AndroidLintTaskType(
    override val internalName: String,
    override val operationMoniker: String,
) : TaskNameFactory.LeafPlatform {
    ProvideLint("provideLint", "provisioning Android Lint"),
    Lint("lint", "running Android Lint"),
}

internal fun ProjectTasksBuilder.setupAndroidLintTasks() {
    val mavenResolver = CliReportingMavenResolver(context.userCacheRoot, context.incrementalCache)
    val processSlots = Semaphore(MAX_LINT_PROCESSES)
    val lintedModules = allModules().alsoPlatforms(Platform.ANDROID).filterModuleType { it != ProductType.ANDROID_TEST }
    lintedModules.withEach {
        tasks.registerTask(
            task = ProvideAndroidLintTask(
                taskName = provideLintTaskName(module),
                module = module,
                mavenResolver = mavenResolver,
                incrementalCache = context.incrementalCache,
                androidSdkHome = context.androidHomeRoot.path,
            ),
            dependsOn = ProvideKotlinCompilerRuntimeTask.TASK_NAME,
        )
    }
    lintedModules.alsoAndroidVariants().withEach {
        val taskName = taskNameInVariant(AndroidLintTaskType.Lint)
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
                add(provideLintTaskName(module))
                add(AndroidModuleTaskType.InstallPlatform.getTaskName(module, platform, isTest = false))
                add(taskNameInVariant(CommonTaskType.Compile))
                if (app != null) add(taskNameInVariant(AndroidModuleTaskType.Prepare))
                addAll(classpaths.modules.map { dependencyJarTaskNameFor(it, platform, buildType) })
            },
        )
    }
}

private fun provideLintTaskName(module: AmperModule): TaskName =
    AndroidLintTaskType.ProvideLint.getTaskName(module, Platform.ANDROID, isTest = false)

private fun ModuleSequenceCtx.taskNameInVariant(type: TaskNameFactory.LeafPlatform): TaskName =
    type.getTaskName(module, platform, isTest = false, variant)