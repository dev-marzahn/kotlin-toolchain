package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ModuleTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.plugins.MergedManifestsRequest
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.generated.ShadowMergedManifest
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import org.jetbrains.amper.tasks.android.AndroidResourcesTask
import org.jetbrains.amper.util.buildVariant

internal fun ProjectTasksBuilder.registerMergedManifestsTask(
    description: TaskFromPluginDescription,
    request: MergedManifestsRequest,
): TaskName<*> = tasks.registerTask {
    MergedManifestsResolveTask(
        taskName = MergedManifestsResolveTask.Name(description, request),
        request = request,
        resourcesByVariant = request.variants.associate { variant ->
            val compilation = Compilation(request.from, Platform.ANDROID, isTest = false, variant.buildVariant)
            variant.name to dependOn(AndroidResourcesTask.Name(compilation))
        },
    )
}

internal class MergedManifestsResolveTask(
    override val taskName: Name,
    private val request: MergedManifestsRequest,
    private val resourcesByVariant: Map<String, TaskDependency<AndroidResourcesTask.Result>>,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        request.node.manifests = resourcesByVariant.map { [variantName, resources] ->
            ShadowMergedManifest().apply {
                variant = variantName
                file = resources.result.mergedManifest
            }
        }
        return EmptyTaskResult
    }

    class Name(
        description: TaskFromPluginDescription,
        request: MergedManifestsRequest,
    ) : ModuleTaskName<EmptyTaskResult>(
        module = description.enabledIn,
        internalName = description.backendTaskId.value + "*resolve-${request.propertyLocation}",
        operationMoniker = "collecting merged manifests for `${request.propertyLocation.joinToString(".")}`",
    )
}
