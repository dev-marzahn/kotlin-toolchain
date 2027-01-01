/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskDependencyBuilder
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.compose.isComposeEnabledFor
import org.jetbrains.amper.tasks.custom.dependOnAppVersionFile
import org.jetbrains.amper.tasks.dependencyCompileTaskNameFor
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.tasks.modulesInScope
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant

internal fun ProjectTasksBuilder.setupAndroidAppTasks() {
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it.isLibrary() }
        .withEach { tasks.registerTask { AndroidLibraryContentCheckTask(checkLibraryContentTask(module), module) } }

    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it != ProductType.KMP_LIB }
        .withEach {
            if (module.androidMainFragment().settings.android.desugaring.enabled) registerDesugaredLibraryTask(module)
            tasks.registerTask { AndroidVariantCheckTask(checkVariantsTask(module), module) }
            module.apkVariants.forEach { androidVariant ->
                val app = AndroidApp(module, androidVariant)
                val dependencies = runtimeDependenciesOf(app)
                tasks.registerTask {
                    val _ = dependOn(dependencies.externalDependenciesTask)
                    AndroidForbiddenDependenciesTask(
                        taskName = AndroidForbiddenDependenciesTask.Name(app.compilation),
                        variant = androidVariant,
                        moduleDependencies = dependencies.resolvedFrom,
                        mavenResolver = context.mavenResolver,
                    )
                }
                dependencies.ofHostApp?.let {
                    registerHostAppVersionsTask(dependencies, it)
                    registerHostAppContentTask(dependencies, it)
                }
                registerAndroidAppTasks(app, dependencies)
            }
        }
}

private class RuntimeDependencies(
    val app: AndroidApp,
    val resolvedFrom: ModuleDependencies,
    val modules: List<AmperModule>,
    val externalDependenciesTask: ResolveExternalDependenciesTask.Name,
    val ofHostApp: RuntimeDependencies?,
)

private fun ProjectTasksBuilder.runtimeDependenciesOf(app: AndroidApp): RuntimeDependencies {
    val inVariant = ModuleSequenceCtx(app.module, moduleDependenciesMap.getValue(app.module), Platform.ANDROID)
        .inAndroidVariant(app.variant)
    val ofHostApp = app.hostApp?.let { runtimeDependenciesOf(it) }
    return RuntimeDependencies(
        app = app,
        resolvedFrom = inVariant.moduleDependencies,
        modules = inVariant.modulesInScope(ResolutionScope.RUNTIME).toList() - ofHostApp?.modules.orEmpty().toSet(),
        externalDependenciesTask = ResolveExternalDependenciesTask.Name(inVariant.resolutionCompilation),
        ofHostApp = ofHostApp,
    )
}

private fun TaskDependencyBuilder.libraries(dependencies: RuntimeDependencies) = RuntimeLibraries(
    resolved = dependOn(dependencies.externalDependenciesTask),
    resolvedForHostApp = dependencies.ofHostApp?.let { dependOn(it.externalDependenciesTask) },
)

private fun ProjectTasksBuilder.registerHostAppVersionsTask(ofTests: RuntimeDependencies, ofHostApp: RuntimeDependencies) {
    tasks.registerTask {
        AndroidHostAppVersionsTask(
            taskName = AndroidHostAppVersionsTask.Name(ofTests.app.compilation),
            dependenciesOfTests = ofTests.resolvedFrom,
            dependenciesOfHostApp = ofHostApp.resolvedFrom,
            mavenResolver = context.mavenResolver,
        )
    }
}

private fun ProjectTasksBuilder.registerHostAppContentTask(ofTests: RuntimeDependencies, ofHostApp: RuntimeDependencies) {
    tasks.registerTask {
        AndroidHostAppContentTask(
            taskName = AndroidHostAppContentTask.Name(ofTests.app.compilation),
            tests = packagedContent(ofTests),
            hostApp = packagedContent(ofHostApp),
        )
    }
}

private fun TaskDependencyBuilder.packagedContent(dependencies: RuntimeDependencies) = PackagedContent(
    module = dependencies.app.module,
    compiledModules = compiledModules(dependencies),
    libraries = libraries(dependencies),
    code = dependOn(dependencies.app.codeTaskName()),
    staticContent = dependOn(AndroidStaticContentTask.Name(dependencies.app.compilation)),
)

private fun ProjectTasksBuilder.registerDesugaredLibraryTask(module: AmperModule) {
    tasks.registerTask {
        ResolveDesugaredLibraryTask(
            taskName = ResolveDesugaredLibraryTask.Name(Compilation(module, Platform.ANDROID)),
            module = module,
            mavenResolver = context.mavenResolver,
        )
    }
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
    tasks.registerTask {
        val _ = dependOn(checkVariantsTask(app.module))
        if (app.hostApp != null) {
            val _ = dependOn(AndroidHostAppVersionsTask.Name(app.compilation))
        }
        androidModules.filter { it.type.isLibrary() }.forEach { val _ = dependOn(checkLibraryContentTask(it)) }
        AndroidResourcesTask(
            taskName = taskName,
            app = app,
            appVersionFile = dependOnAppVersionFile(app.module),
            androidModuleDependencies = androidModules,
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            buildTools = dependOn(app.buildToolsTask()),
            platformJar = dependOn(app.platformTask()),
            libraries = libraries(dependencies),
        )
    }
}

private fun checkLibraryContentTask(library: AmperModule) =
    AndroidLibraryContentCheckTask.Name(Compilation(library, Platform.ANDROID))

private fun checkVariantsTask(module: AmperModule) =
    AndroidVariantCheckTask.Name(Compilation(module, Platform.ANDROID))

private fun ProjectTasksBuilder.registerStaticContentTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = AndroidStaticContentTask.Name(app.compilation)
    val composeModules = (dependencies.modules + app.module).filter { Platform.ANDROID in it.leafPlatforms && isComposeEnabledFor(it) }
    tasks.registerTask {
        AndroidStaticContentTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            libraries = libraries(dependencies),
            generatedAssetsProviders = composeModules.map {
                dependOn(AndroidComposeResourcesTask.Name(it.androidMainFragment()))
            },
        )
    }
}

private fun ProjectTasksBuilder.registerDexTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = AndroidDexTask.Name(app.compilation)
    tasks.registerTask {
        AndroidDexTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            userCacheRoot = context.userCacheRoot,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            dependencies = codeDependencies(app, dependencies),
        )
    }
}

private fun ProjectTasksBuilder.registerShrinkTask(app: AndroidApp, dependencies: RuntimeDependencies) {
    val taskName = AndroidShrinkTask.Name(app.compilation)
    tasks.registerTask {
        AndroidShrinkTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            dependencies = codeDependencies(app, dependencies),
            buildTools = dependOn(app.buildToolsTask()),
        )
    }
}

private fun ProjectTasksBuilder.registerBuildTask(app: AndroidApp) {
    val taskName = AndroidApkTask.Name(app.compilation)
    tasks.registerTask {
        val _ = dependOn(AndroidForbiddenDependenciesTask.Name(app.compilation))
        if (app.hostApp != null) {
            val _ = dependOn(AndroidHostAppContentTask.Name(app.compilation))
        }
        AndroidApkTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            code = dependOn(app.codeTaskName()),
            staticContent = dependOn(AndroidStaticContentTask.Name(app.compilation)),
        )
    }
}

private fun ProjectTasksBuilder.registerRunTask(app: AndroidApp) {
    val usesDefaultSystemImage = runSettings.deviceId == null
    tasks.registerTask {
        if (usesDefaultSystemImage) {
            val _ = dependOn(GetAndroidPlatformFileFromPackageTask.InstallSystemImageTaskName(Compilation(app.module, Platform.ANDROID)))
        }
        val _ = dependOn(GetAndroidPlatformFileFromPackageTask.InstallCmdlineToolsTaskName)
        val _ = dependOn(GetAndroidPlatformFileFromPackageTask.InstallPlatformToolsTaskName)
        AndroidRunTask(
            taskName = AndroidRunTask.Name(app.compilation),
            app = app,
            runSettings = runSettings,
            androidSdkPath = context.androidHomeRoot.path,
            avdPath = AndroidLocationsSingleton.avdLocation,
            emulator = dependOn(GetAndroidPlatformFileFromPackageTask.InstallEmulatorTaskName),
            resources = dependOn(AndroidResourcesTask.Name(app.compilation)),
            androidBuild = dependOn(AndroidApkTask.Name(app.compilation)),
        )
    }
}

private fun ProjectTasksBuilder.registerBundleTask(app: AndroidApp) {
    val taskName = app.bundleTaskName()
    tasks.registerTask {
        val _ = dependOn(AndroidForbiddenDependenciesTask.Name(app.compilation))
        AndroidAppBundleTask(
            taskName = taskName,
            app = app,
            incrementalCache = context.incrementalCache,
            taskOutputRoot = context.getTaskOutputPath(taskName),
            shrunkCode = dependOn(AndroidShrinkTask.Name(app.compilation)),
            staticContent = dependOn(AndroidStaticContentTask.Name(app.compilation)),
        )
    }
}

private fun TaskDependencyBuilder.codeDependencies(app: AndroidApp, dependencies: RuntimeDependencies) = AndroidCodeDependencies(
    resources = dependOn(AndroidResourcesTask.Name(app.compilation)),
    platformJar = dependOn(app.platformTask()),
    libraries = libraries(dependencies),
    modules = compiledModules(dependencies),
    modulesInHostApp = dependencies.ofHostApp?.let { compiledModules(it) }.orEmpty(),
    desugaredLibrary = if (app.processApp.settings.desugaring.enabled) {
        dependOn(ResolveDesugaredLibraryTask.Name(Compilation(app.processApp.module, Platform.ANDROID)))
    } else {
        null
    },
)

private fun TaskDependencyBuilder.compiledModules(dependencies: RuntimeDependencies): List<TaskDependency<JvmCompileTask.Result>> =
    [dependOn(JvmCompileTask.Name(dependencies.app.compilation))] + dependencies.modules.map {
        dependOn(dependencyCompileTaskNameFor(it, Platform.ANDROID, dependencies.app.variant.buildType))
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
