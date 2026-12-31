package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.jdkSettings
import org.jetbrains.amper.frontend.jvmSettings
import org.jetbrains.amper.frontend.schema.DesktopAppSettings
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.ProjectTasksBuilder.Companion.getTaskOutputPath
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.getModuleDependencies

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

    val classpathTaskName = DesktopAppClasspathTaskName(Compilation(module, Platform.JVM))
    tasks.registerTask {
        JvmRuntimeClasspathTask(
            taskName = classpathTaskName,
            module = module,
            isTest = false,
            classpathElements = buildList {
                add(dependOn(mainJarTaskName))
                dependencyModules.forEach { add(dependOn(jarTaskName(it))) }
                add(dependOn(ResolveExternalDependenciesTask.Name(Compilation(module, Platform.JVM))))
            },
        )
    }

    val dmgTaskName = DmgTask.Name(Compilation(module, Platform.JVM))
    tasks.registerTask {
        DmgTask(
            taskName = dmgTaskName,
            module = module,
            desktopApp = desktopApp,
            taskOutputRoot = context.getTaskOutputPath(dmgTaskName),
            incrementalCache = context.incrementalCache,
            mainJar = dependOn(mainJarTaskName),
            runtimeClasspath = dependOn(classpathTaskName),
            jdkDependency = dependOn(ProvideJdkTask.Name(module.jdkSettings)),
        )
    }
}

private fun jarTaskName(module: AmperModule) =
    JvmClassesJarTask.Name(Compilation(module, Platform.JVM))

private class DesktopAppClasspathTaskName(compilation: Compilation) : CompilationTaskName<JvmRuntimeClasspathTask.Result>(
    compilation = compilation,
    internalName = "desktopAppClasspath",
    operationMoniker = "assembling the classpath of the desktop app",
)
