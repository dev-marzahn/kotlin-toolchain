package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.getModuleDependencies
import org.jetbrains.amper.tasks.getTaskName
import org.jetbrains.amper.util.BuildType

internal fun ProjectTasksBuilder.setupAndroidAppTasks(moduleDependenciesMap: Map<AmperModule, ModuleDependencies>) {
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.KMP_LIB }
        .withEach {
            val runtimeModules = moduleDependenciesMap.getValue(module)
                .getModuleDependencies(isTest = false, Platform.ANDROID, ResolutionScope.RUNTIME)
                .toList()
            if (module.androidMainFragment().settings.android.desugaring.enabled) registerDesugaredLibraryTask(module)
            BuildType.entries.forEach { registerAndroidAppTasks(AndroidApp(module, it), runtimeModules) }
        }
}

private fun ProjectTasksBuilder.registerDesugaredLibraryTask(module: AmperModule) {
    tasks.registerTask(
        ResolveDesugaredLibraryTask(
            taskName = AndroidModuleTaskType.ResolveDesugaredLibrary.getTaskName(module, Platform.ANDROID, isTest = false),
            module = module,
            userCacheRoot = context.userCacheRoot,
            incrementalCache = context.incrementalCache,
        )
    )
}

private fun ProjectTasksBuilder.registerAndroidAppTasks(app: AndroidApp, runtimeModules: List<AmperModule>) {
    registerPrepareTask(app, runtimeModules)
    registerStaticContentTask(app, runtimeModules)
    when (app.buildType) {
        BuildType.Debug -> registerDexTask(app, runtimeModules)
        BuildType.Release -> {
            registerShrinkTask(app, runtimeModules)
            registerBundleTask(app)
        }
    }
    registerBuildTask(app)
}

private fun ProjectTasksBuilder.registerPrepareTask(app: AndroidApp, runtimeModules: List<AmperModule>) {
    val taskName = app.taskName(AndroidModuleTaskType.Prepare)
    tasks.registerTask(
        task = AndroidPrepareTask(
            taskName = taskName,
            app = app,
            androidModuleDependencies = runtimeModules.filter { Platform.ANDROID in it.leafPlatforms },
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
        ),
        dependsOn = [app.buildToolsTask(), app.platformTask(), app.externalDependenciesTask()],
    )
}

private fun ProjectTasksBuilder.registerStaticContentTask(app: AndroidApp, runtimeModules: List<AmperModule>) {
    val taskName = app.taskName(AndroidModuleTaskType.StaticContent)
    val composeModules = (runtimeModules + app.module).filter { Platform.ANDROID in it.leafPlatforms && isComposeEnabledFor(it) }
    tasks.registerTask(
        task = AndroidStaticContentTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = composeModules.map {
            AndroidFragmentTaskType.PrepareComposeResources.getTaskName(it.androidMainFragment())
        } + app.externalDependenciesTask(),
    )
}

private fun ProjectTasksBuilder.registerDexTask(app: AndroidApp, runtimeModules: List<AmperModule>) {
    val taskName = app.taskName(AndroidModuleTaskType.Code)
    tasks.registerTask(
        task = AndroidDexTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
        ),
        dependsOn = app.codeDependencies(runtimeModules),
    )
}

private fun ProjectTasksBuilder.registerShrinkTask(app: AndroidApp, runtimeModules: List<AmperModule>) {
    val taskName = app.taskName(AndroidModuleTaskType.Code)
    tasks.registerTask(
        task = AndroidShrinkTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.codeDependencies(runtimeModules) + app.buildToolsTask(),
    )
}

private fun ProjectTasksBuilder.registerBuildTask(app: AndroidApp) {
    val taskName = app.taskName(AndroidModuleTaskType.Build)
    tasks.registerTask(
        task = AndroidBuildTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.packagingDependencies(),
    )
}

private fun ProjectTasksBuilder.registerBundleTask(app: AndroidApp) {
    val taskName = AndroidModuleTaskType.Bundle.getTaskName(app.module, Platform.ANDROID, isTest = false)
    tasks.registerTask(
        task = AndroidBundleTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.packagingDependencies(),
    )
}

private fun AndroidApp.packagingDependencies(): List<TaskName> =
    [taskName(AndroidModuleTaskType.Code), taskName(AndroidModuleTaskType.StaticContent)]

private fun AndroidApp.codeDependencies(runtimeModules: List<AmperModule>): List<TaskName> = buildList {
    add(taskName(AndroidModuleTaskType.Prepare))
    add(platformTask())
    add(externalDependenciesTask())
    addAll((listOf(module) + runtimeModules).map { compileTask(it) })
    if (settings.desugaring.enabled) {
        add(AndroidModuleTaskType.ResolveDesugaredLibrary.getTaskName(module, Platform.ANDROID, isTest = false))
    }
}

private fun AndroidApp.compileTask(compiledModule: AmperModule): TaskName =
    if (Platform.ANDROID in compiledModule.leafPlatforms) {
        CommonTaskType.Compile.getTaskName(compiledModule, Platform.ANDROID, isTest = false, buildType)
    } else {
        CommonTaskType.Compile.getTaskName(compiledModule, Platform.JVM, isTest = false)
    }

private fun AndroidApp.taskName(type: AndroidModuleTaskType): TaskName =
    type.getTaskName(module, Platform.ANDROID, isTest = false, buildType)

private fun AndroidApp.buildToolsTask(): TaskName =
    AndroidModuleTaskType.InstallBuildTools.getTaskName(module, Platform.ANDROID, isTest = false)

private fun AndroidApp.platformTask(): TaskName =
    AndroidModuleTaskType.InstallPlatform.getTaskName(module, Platform.ANDROID, isTest = false)

private fun AndroidApp.externalDependenciesTask(): TaskName =
    CommonTaskType.Dependencies.getTaskName(module, Platform.ANDROID, isTest = false)
