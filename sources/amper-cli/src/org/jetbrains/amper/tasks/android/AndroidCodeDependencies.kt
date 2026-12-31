package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask

internal class AndroidCodeDependencies(
    val resources: TaskDependency<AndroidResourcesTask.Result>,
    val platformJar: TaskDependency<GetAndroidPlatformJarTask.Result>,
    val externalDependencies: TaskDependency<ResolveExternalDependenciesTask.Result>,
    val modules: List<TaskDependency<JvmCompileTask.Result>>,
    val desugaredLibrary: TaskDependency<ResolveDesugaredLibraryTask.Result>?,
)
