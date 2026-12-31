package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.plugins.PlatformClasspathsRequest
import org.jetbrains.amper.frontend.plugins.RequestedCompilation
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.inModel
import org.jetbrains.amper.tasks.ModuleSequenceCtx
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.jvm.compileClasspathOf
import org.jetbrains.amper.util.BuildVariant

internal fun ProjectTasksBuilder.registerPlatformClasspathsTask(
    description: TaskFromPluginDescription,
    request: PlatformClasspathsRequest,
): TaskName<*> = tasks.registerTask {
    PlatformClasspathsResolveTask(
        taskName = PlatformClasspathsResolveTask.Name(description, request),
        request = request,
        classpaths = request.compilations.map {
            PlatformClasspathsResolveTask.ClasspathOfCompilation(it, compileClasspathOf(debugVariantOf(it)))
        },
    )
}

private fun ProjectTasksBuilder.debugVariantOf(compilation: RequestedCompilation): ModuleSequenceCtx =
    ModuleSequenceCtx(
        module = compilation.module,
        moduleDependencies = moduleDependenciesMap.getValue(compilation.module),
        platform = compilation.platform.inModel,
        isTest = compilation.isTest,
    ).inAndroidVariant(BuildVariant.Debug)
