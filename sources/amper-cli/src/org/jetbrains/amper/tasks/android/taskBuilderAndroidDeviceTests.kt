package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Mutex
import org.jetbrains.amper.engine.TaskDependencyBuilder
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.ProjectTasksBuilder

internal fun ProjectTasksBuilder.setupAndroidDeviceTestTasks() {
    val oneRunAtATime = Mutex()
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it == ProductType.ANDROID_TEST }
        .withEach {
            module.apkVariants.forEach { variant ->
                registerDeviceTestTask(AndroidApp(module, variant), oneRunAtATime)
            }
        }
}

private fun ProjectTasksBuilder.registerDeviceTestTask(testApp: AndroidApp, oneRunAtATime: Mutex) {
    tasks.registerTask {
        AndroidDeviceTestTask(
            taskName = AndroidDeviceTestTask.Name(testApp.compilation),
            testApp = builtApp(testApp),
            testedApp = testApp.testedApp?.let { builtApp(it) },
            runSettings = runSettings,
            buildOutputRoot = context.buildOutputRoot,
            oneRunAtATime = oneRunAtATime,
            platformTools = dependOn(GetAndroidPlatformFileFromPackageTask.InstallPlatformToolsTaskName),
        )
    }
}

private fun TaskDependencyBuilder.builtApp(app: AndroidApp) =
    AndroidDeviceTestTask.BuiltApp(app, build = dependOn(AndroidApkTask.Name(app.compilation)))
