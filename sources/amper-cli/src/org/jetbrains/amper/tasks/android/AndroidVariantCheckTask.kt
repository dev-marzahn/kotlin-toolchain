package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskResult
import org.slf4j.LoggerFactory

internal class AndroidVariantCheckTask(
    override val taskName: Name,
    private val module: AmperModule,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): EmptyTaskResult {
        refuseUnsupportedParts()
        warnAboutUnknownVariants()
        return EmptyTaskResult
    }

    private fun refuseUnsupportedParts() {
        val unsupported = module.unsupportedVariantFolders()
        if (unsupported.isEmpty()) return
        userReadableError(
            "This version doesn't support these parts of a single Android variant yet. " +
                    "Remove them from the module '${module.userReadableName}':\n" +
                    unsupported.joinToString("\n") { "  - variant '${it.variant}': ${it.part}" }
        )
    }

    private fun warnAboutUnknownVariants() {
        val folders = module.unknownVariantFolders()
        if (folders.isEmpty()) return
        val explanation = if (module.type == ProductType.ANDROID_TEST) {
            "A module of device tests is built from the same folders for each variant of the tested app"
        } else {
            "Its variants are: ${module.androidVariants.joinToString { it.name }}"
        }
        logger.warn(
            "These folders of the module '${module.userReadableName}' are ignored, because it has no Android variant, " +
                    "platform or alias of that name: ${folders.joinToString()}. $explanation"
        )
    }

    private val logger = LoggerFactory.getLogger(javaClass)

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "checkVariants",
        operationMoniker = "checking Android variants",
    )
}

internal data class UnsupportedVariantPart(val variant: String, val part: String)
