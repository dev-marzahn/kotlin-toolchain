package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskResult

internal class AndroidVariantCheckTask(
    override val taskName: TaskName,
    private val module: AmperModule,
) : Task {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): TaskResult {
        val unsupported = module.unsupportedVariantProperties() + module.unsupportedVariantFolders()
        if (unsupported.isNotEmpty()) {
            userReadableError(
                "This version doesn't support dependencies or folders of a single Android variant yet. " +
                        "Remove these from the module '${module.userReadableName}':\n" +
                        unsupported.joinToString("\n") { "  - variant '${it.variant}': ${it.part}" }
            )
        }
        return EmptyTaskResult
    }
}

internal data class UnsupportedVariantPart(val variant: String, val part: String)
