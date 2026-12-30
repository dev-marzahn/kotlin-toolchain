package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.TaskNameFactory
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.getTaskName
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant

internal fun ProjectTasksBuilder.setupAndroidAppTasks() {
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.KMP_LIB }
        .withEach {
            if (module.androidMainFragment().settings.android.desugaring.enabled) registerDesugaredLibraryTask(module)
            tasks.registerTask(AndroidVariantCheckTask(checkVariantsTask(module), module))
            module.androidVariants.forEach { androidVariant ->
                val app = AndroidApp(module, androidVariant)
                val runtimeModules = copy(variant = app.variant).modulesInScope(ResolutionScope.RUNTIME).toList()
                registerAndroidAppTasks(app, runtimeModules)
            }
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
    when (app.variant.buildType) {
        BuildType.Debug -> registerDexTask(app, runtimeModules)
        BuildType.Release -> {
            registerShrinkTask(app, runtimeModules)
            registerBundleTask(app)
        }
    }
    registerBuildTask(app)
    registerRunTask(app)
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
        dependsOn = [
            app.buildToolsTask(),
            app.platformTask(),
            app.externalDependenciesTask(),
            checkVariantsTask(app.module),
        ],
    )
}

private fun checkVariantsTask(module: AmperModule): TaskName =
    AndroidModuleTaskType.CheckVariants.getTaskName(module, Platform.ANDROID, isTest = false)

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
            add(app.taskName(AndroidModuleTaskType.Build))
        },
    )
}

private fun ProjectTasksBuilder.registerBundleTask(app: AndroidApp) {
    val taskName = app.bundleTaskName()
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
    add(taskName(CommonTaskType.Compile))
    addAll(runtimeModules.map { compileTask(it) })
    if (settings.desugaring.enabled) {
        add(AndroidModuleTaskType.ResolveDesugaredLibrary.getTaskName(module, Platform.ANDROID, isTest = false))
    }
}

private fun AndroidApp.compileTask(compiledModule: AmperModule): TaskName =
    if (Platform.ANDROID in compiledModule.leafPlatforms) {
        CommonTaskType.Compile.getTaskName(compiledModule, Platform.ANDROID, isTest = false, variant.buildType)
    } else {
        CommonTaskType.Compile.getTaskName(compiledModule, Platform.JVM, isTest = false)
    }

private fun AndroidApp.taskName(type: TaskNameFactory.LeafPlatform): TaskName =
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

private fun AndroidApp.externalDependenciesTask(): TaskName =
    CommonTaskType.Dependencies.getTaskName(module, Platform.ANDROID, isTest = false)
