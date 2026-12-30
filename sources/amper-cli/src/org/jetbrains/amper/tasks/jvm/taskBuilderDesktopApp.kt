package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.jdkSettings
import org.jetbrains.amper.frontend.jvmSettings
import org.jetbrains.amper.frontend.schema.DesktopAppSettings
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.tasks.CommonTaskType
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.TaskNameFactory
import org.jetbrains.amper.tasks.getModuleDependencies
import org.jetbrains.amper.tasks.getTaskName

internal val AmperModule.desktopApp: DesktopAppSettings?
    get() = if (type == ProductType.JVM_APP) jvmSettings.desktopApp else null

internal fun ProjectTasksBuilder.setupDesktopAppTasks() {
    if (!OsFamily.current.isMac) return
    allModules().withEach {
        module.desktopApp?.let { registerDmgTasks(module, it, moduleDependencies) }
    }
}

private fun ProjectTasksBuilder.registerDmgTasks(
    module: AmperModule,
    desktopApp: DesktopAppSettings,
    moduleDependencies: ModuleDependencies,
) {
    val dependencyModules =
        moduleDependencies.getModuleDependencies(isTest = false, Platform.JVM, ResolutionScope.RUNTIME)
    val mainJarTaskName = jarTaskName(module)

    val classpathTaskName = DesktopAppTaskType.Classpath.getTaskName(module, Platform.JVM)
    tasks.registerTask(
        JvmRuntimeClasspathTask(taskName = classpathTaskName, module = module, isTest = false),
        dependsOn = buildList {
            add(mainJarTaskName)
            addAll(dependencyModules.map(::jarTaskName))
            add(CommonTaskType.Dependencies.getTaskName(module, Platform.JVM, isTest = false))
        },
    )

    val dmgTaskName = DesktopAppTaskType.Dmg.getTaskName(module, Platform.JVM)
    tasks.registerTask(
        DmgTask(
            taskName = dmgTaskName,
            module = module,
            desktopApp = desktopApp,
            taskOutputRoot = context.getTaskOutputPath(dmgTaskName),
            incrementalCache = context.incrementalCache,
        ),
        dependsOn = [mainJarTaskName, classpathTaskName, provideJdkTaskName(module.jdkSettings)],
    )
}

private fun jarTaskName(module: AmperModule): TaskName =
    CommonTaskType.Jar.getTaskName(module, Platform.JVM, isTest = false)

private enum class DesktopAppTaskType(
    override val internalName: String,
    override val operationMoniker: String,
) : TaskNameFactory.LeafPlatform {
    Classpath("desktopAppClasspath", "assembling the classpath of the desktop app"),
    Dmg("dmg", "packaging DMG"),
}
