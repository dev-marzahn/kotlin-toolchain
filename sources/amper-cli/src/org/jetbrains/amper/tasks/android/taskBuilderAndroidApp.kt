/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.TaskNameFactory
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.dependencyCompilationTaskNameFor
import org.jetbrains.amper.tasks.getTaskName
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.apkVariants

internal fun ProjectTasksBuilder.setupAndroidAppTasks() {
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it.isLibrary() }
        .withEach { tasks.registerTask(AndroidLibraryContentCheckTask(checkLibraryContentTask(module), module)) }

    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.KMP_LIB }
        .withEach {
            if (module.androidMainFragment().settings.android.desugaring.enabled) registerDesugaredLibraryTask(module)
            tasks.registerTask(AndroidVariantCheckTask(checkVariantsTask(module), module))
            module.apkVariants.forEach { androidVariant ->
                val app = AndroidApp(module, androidVariant)
                val inVariant = inAndroidVariant(app.variant)
                val dependencies = inVariant.runtimeDependencies()
                tasks.registerTask(
                    task = AndroidForbiddenDependenciesTask(
                        taskName = app.taskName(AndroidModuleTaskType.CheckForbiddenDependencies),
                        variant = androidVariant,
                        moduleDependencies = inVariant.moduleDependencies,
                        userCacheRoot = context.userCacheRoot,
                        incrementalCache = context.incrementalCache,
                    ),
                    dependsOn = [dependencies.externalDependenciesTask],
                )
                registerAndroidAppTasks(app, dependencies)
            }
        }
}

private class RuntimeDependencies(val modules: List<AmperModule>, val externalDependenciesTask: TaskName)

private fun ModuleSequenceCtx.runtimeDependencies() = RuntimeDependencies(
    modules = modulesInScope(ResolutionScope.RUNTIME).toList(),
    externalDependenciesTask = resolutionTaskName(CommonTaskType.Dependencies),
)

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

private fun ProjectTasksBuilder.registerAndroidAppTasks(app: AndroidApp, dependencies: RuntimeDependencies) {
    registerPrepareTask(app, dependencies)
    registerStaticContentTask(app, dependencies)
    when (app.variant.buildType) {
        BuildType.Debug -> registerDexTask(app, dependencies)
        BuildType.Release -> {
            registerShrinkTask(app, dependencies)
            registerBundleTask(app)
        }
    }
    registerBuildTask(app)
    if (app.module.type.isApplication()) registerRunTask(app)
}

private fun ProjectTasksBuilder.registerPrepareTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = app.taskName(AndroidModuleTaskType.Prepare)
    val androidModules = dependencies.modules.filter { Platform.ANDROID in it.leafPlatforms }
    tasks.registerTask(
        task = AndroidResourcesTask(
            taskName = taskName,
            app = app,
            androidModuleDependencies = androidModules,
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
        ),
        dependsOn = [
            app.buildToolsTask(),
            app.platformTask(),
            dependencies.externalDependenciesTask,
            checkVariantsTask(app.module),
        ] + androidModules.filter { it.type.isLibrary() }.map(::checkLibraryContentTask),
    )
}

private fun checkLibraryContentTask(library: AmperModule): TaskName =
    AndroidModuleTaskType.CheckLibraryContent.getTaskName(library, Platform.ANDROID, isTest = false)

private fun checkVariantsTask(module: AmperModule): TaskName =
    AndroidModuleTaskType.CheckVariants.getTaskName(module, Platform.ANDROID, isTest = false)

private fun ProjectTasksBuilder.registerStaticContentTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = app.taskName(AndroidModuleTaskType.StaticContent)
    val composeModules = (dependencies.modules + app.module).filter { Platform.ANDROID in it.leafPlatforms && isComposeEnabledFor(it) }
    tasks.registerTask(
        task = AndroidStaticContentTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = composeModules.map {
            AndroidFragmentTaskType.PrepareComposeResources.getTaskName(it.androidMainFragment())
        } + dependencies.externalDependenciesTask,
    )
}

private fun ProjectTasksBuilder.registerDexTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = app.taskName(AndroidModuleTaskType.Code)
    tasks.registerTask(
        task = AndroidDexTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
        ),
        dependsOn = app.codeDependencies(dependencies),
    )
}

private fun ProjectTasksBuilder.registerShrinkTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = app.taskName(AndroidModuleTaskType.Code)
    tasks.registerTask(
        task = AndroidShrinkTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.codeDependencies(dependencies) + app.buildToolsTask(),
    )
}

private fun ProjectTasksBuilder.registerBuildTask(app: AndroidApp) {
    val taskName = app.taskName(AndroidModuleTaskType.Build)
    tasks.registerTask(
        task = AndroidApkTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.packagingDependencies(),
    )
}

private fun ProjectTasksBuilder.registerRunTask(app: AndroidApp) {
    val usesDefaultSystemImage = runSettings.deviceId == null
    tasks.registerTask(
        task = AndroidRunTask(
            taskName = app.taskName(CommonTaskType.Run),
            app = app,
            runSettings = runSettings,
            androidSdkPath = context.androidHomeRoot.path,
            avdPath = AndroidLocationsSingleton.avdLocation,
        ),
        dependsOn = buildList {
            if (usesDefaultSystemImage) {
                add(AndroidModuleTaskType.InstallSystemImage.getTaskName(app.module, Platform.ANDROID, isTest = false))
            }
            add(AndroidGlobalTaskType.InstallCmdlineTools)
            add(AndroidGlobalTaskType.InstallPlatformTools)
            add(AndroidGlobalTaskType.InstallEmulator)
            add(app.taskName(AndroidModuleTaskType.Prepare))
            add(app.taskName(AndroidModuleTaskType.Build))
        },
    )
}

private fun ProjectTasksBuilder.registerBundleTask(app: AndroidApp) {
    val taskName = app.bundleTaskName()
    tasks.registerTask(
        task = AndroidAppBundleTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.packagingDependencies(),
    )
}

private fun AndroidApp.packagingDependencies(): List<TaskName> = [
    taskName(AndroidModuleTaskType.CheckForbiddenDependencies),
    taskName(AndroidModuleTaskType.Code),
    taskName(AndroidModuleTaskType.StaticContent),
]

private fun AndroidApp.codeDependencies(dependencies: RuntimeDependencies): List<TaskName> = buildList {
    add(taskName(AndroidModuleTaskType.Prepare))
    add(platformTask())
    add(dependencies.externalDependenciesTask)
    add(taskName(CommonTaskType.Compile))
    addAll(dependencies.modules.map { dependencyCompilationTaskNameFor(it, Platform.ANDROID, variant) })
    if (settings.desugaring.enabled) {
        add(AndroidModuleTaskType.ResolveDesugaredLibrary.getTaskName(module, Platform.ANDROID, isTest = false))
    }
}

internal fun AndroidApp.taskName(type: TaskNameFactory.LeafPlatform): TaskName =
    type.getTaskName(module, Platform.ANDROID, isTest = false, variant)

private fun AndroidApp.bundleTaskName(): TaskName =
    if (variant == BuildVariant.Release) {
        AndroidModuleTaskType.Bundle.getTaskName(module, Platform.ANDROID, isTest = false)
    } else {
        taskName(AndroidModuleTaskType.Bundle)
    }

private fun AndroidApp.buildToolsTask(): TaskName =
    AndroidModuleTaskType.InstallBuildTools.getTaskName(module, Platform.ANDROID, isTest = false)

private fun AndroidApp.platformTask(): TaskName =
    AndroidModuleTaskType.InstallPlatform.getTaskName(module, Platform.ANDROID, isTest = false)
