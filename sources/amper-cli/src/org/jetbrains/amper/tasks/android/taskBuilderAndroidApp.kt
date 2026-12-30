/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.dependencyCompilationTaskNameFor
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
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
                        taskName = AndroidForbiddenDependenciesTask.Name(app.compilation),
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

private class RuntimeDependencies(val modules: List<AmperModule>, val externalDependenciesTask: ResolveExternalDependenciesTask.Name)

private fun ModuleSequenceCtx.runtimeDependencies() = RuntimeDependencies(
    modules = modulesInScope(ResolutionScope.RUNTIME).toList(),
    externalDependenciesTask = ResolveExternalDependenciesTask.Name(resolutionCompilation),
)

private fun ProjectTasksBuilder.registerDesugaredLibraryTask(module: AmperModule) {
    tasks.registerTask(
        ResolveDesugaredLibraryTask(
            taskName = ResolveDesugaredLibraryTask.Name(Compilation(module, Platform.ANDROID)),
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
    val taskName = AndroidResourcesTask.Name(app.compilation)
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

private fun checkLibraryContentTask(library: AmperModule) =
    AndroidLibraryContentCheckTask.Name(Compilation(library, Platform.ANDROID))

private fun checkVariantsTask(module: AmperModule) =
    AndroidVariantCheckTask.Name(Compilation(module, Platform.ANDROID))

private fun ProjectTasksBuilder.registerStaticContentTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = AndroidStaticContentTask.Name(app.compilation)
    val composeModules = (dependencies.modules + app.module).filter { Platform.ANDROID in it.leafPlatforms && isComposeEnabledFor(it) }
    tasks.registerTask(
        task = AndroidStaticContentTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = composeModules.map {
            AndroidComposeResourcesTask.Name(it.androidMainFragment())
        } + dependencies.externalDependenciesTask,
    )
}

private fun ProjectTasksBuilder.registerDexTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = AndroidDexTask.Name(app.compilation)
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
    val taskName = AndroidShrinkTask.Name(app.compilation)
    tasks.registerTask(
        task = AndroidShrinkTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.codeDependencies(dependencies) + app.buildToolsTask(),
    )
}

private fun ProjectTasksBuilder.registerBuildTask(app: AndroidApp) {
    val taskName = AndroidApkTask.Name(app.compilation)
    tasks.registerTask(
        task = AndroidApkTask(taskName, app, context.incrementalCache, context.getTaskOutputPath(taskName)),
        dependsOn = app.packagingDependencies(),
    )
}

private fun ProjectTasksBuilder.registerRunTask(app: AndroidApp) {
    val usesDefaultSystemImage = runSettings.deviceId == null
    tasks.registerTask(
        task = AndroidRunTask(
            taskName = AndroidRunTask.Name(app.compilation),
            app = app,
            runSettings = runSettings,
            androidSdkPath = context.androidHomeRoot.path,
            avdPath = AndroidLocationsSingleton.avdLocation,
        ),
        dependsOn = buildList {
            if (usesDefaultSystemImage) {
                add(GetAndroidPlatformFileFromPackageTask.InstallSystemImageTaskName(Compilation(app.module, Platform.ANDROID)))
            }
            add(GetAndroidPlatformFileFromPackageTask.InstallCmdlineToolsTaskName)
            add(GetAndroidPlatformFileFromPackageTask.InstallPlatformToolsTaskName)
            add(GetAndroidPlatformFileFromPackageTask.InstallEmulatorTaskName)
            add(AndroidResourcesTask.Name(app.compilation))
            add(AndroidApkTask.Name(app.compilation))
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

private fun AndroidApp.packagingDependencies(): List<TaskName<*>> = [
    AndroidForbiddenDependenciesTask.Name(compilation),
    codeTaskName(),
    AndroidStaticContentTask.Name(compilation),
]

private fun AndroidApp.codeDependencies(dependencies: RuntimeDependencies): List<TaskName<*>> = buildList {
    add(AndroidResourcesTask.Name(compilation))
    add(platformTask())
    add(dependencies.externalDependenciesTask)
    add(JvmCompileTask.Name(compilation))
    addAll(dependencies.modules.map { dependencyCompilationTaskNameFor(it, Platform.ANDROID, variant) })
    if (settings.desugaring.enabled) {
        add(ResolveDesugaredLibraryTask.Name(Compilation(module, Platform.ANDROID)))
    }
}

private fun AndroidApp.codeTaskName(): TaskName<AndroidAppCodeProvider> = when (variant.buildType) {
    BuildType.Debug -> AndroidDexTask.Name(compilation)
    BuildType.Release -> AndroidShrinkTask.Name(compilation)
}

private fun AndroidApp.bundleTaskName(): AndroidAppBundleTask.Name =
    if (variant == BuildVariant.Release) {
        AndroidAppBundleTask.Name(Compilation(module, Platform.ANDROID))
    } else {
        AndroidAppBundleTask.Name(compilation)
    }

private fun AndroidApp.buildToolsTask() =
    GetAndroidPlatformFileFromPackageTask.InstallBuildToolsTaskName(Compilation(module, Platform.ANDROID))

private fun AndroidApp.platformTask() =
    GetAndroidPlatformJarTask.Name(Compilation(module, Platform.ANDROID))
