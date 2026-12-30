package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Mutex
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.util.apkVariants

internal fun ProjectTasksBuilder.setupAndroidDeviceTestTasks() {
    val oneRunAtATime = Mutex()
    allModules().alsoPlatforms(Platform.ANDROID)
        .filterModuleType { it == ProductType.ANDROID_TEST }
        .withEach {
            module.apkVariants.forEach { variant ->
                val testedApp = module.testedApp?.let { tested ->
                    AndroidApp(tested, tested.apkVariants.single { it.name == variant.name })
                }
                registerDeviceTestTask(AndroidApp(module, variant), testedApp, oneRunAtATime)
            }
        }
}

private fun ProjectTasksBuilder.registerDeviceTestTask(testApp: AndroidApp, testedApp: AndroidApp?, oneRunAtATime: Mutex) {
    tasks.registerTask(
        task = AndroidDeviceTestTask(
            taskName = testApp.taskName(CommonTaskType.Test),
            testApp = testApp,
            testedApp = testedApp,
            runSettings = runSettings,
            buildOutputRoot = context.buildOutputRoot,
            oneRunAtATime = oneRunAtATime,
        ),
        dependsOn = listOfNotNull(testApp, testedApp).map { it.taskName(AndroidModuleTaskType.Build) } +
                AndroidGlobalTaskType.InstallPlatformTools,
    )
}
