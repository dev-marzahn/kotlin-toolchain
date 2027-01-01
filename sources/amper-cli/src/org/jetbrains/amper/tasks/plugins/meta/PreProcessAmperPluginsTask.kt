/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.context.AmperProjectRoot
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ProjectTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.plugins.PluginManifest
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.incrementalcache.executeForSerializable
import org.jetbrains.amper.jdk.provisioning.JdkProvider
import org.jetbrains.amper.jvm.FreestandingJdkProvisioning
import org.jetbrains.amper.jvm.getDefaultJdk
import org.jetbrains.amper.plugins.PluginDataWithDiagnostics
import org.jetbrains.amper.plugins.runAmperSchemaProcessor
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.tasks.TaskResult

/**
 * This task is never marked as failed and doesn't report any diagnostics itself.
 *
 * All the diagnostics are reported later by individual per-plugin tasks.
 *
 * @see BuildAmperPluginInfoTask
 * @see org.jetbrains.amper.plugins.preparePlugins
 */
class PreProcessAmperPluginsTask(
    private val projectRoot: AmperProjectRoot,
    private val incrementalCache: IncrementalCache,
    private val processRunner: ProcessRunner,
    private val jdkProvider: JdkProvider,
    private val pluginModules: List<AmperModule>,
) : Task<PreProcessAmperPluginsTask.Result> {
    override val taskName = TaskName

    init {
        require(pluginModules.all { it.type == ProductType.JVM_AMPER_PLUGIN })
    }

    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    @OptIn(FreestandingJdkProvisioning::class)
    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val plugins = pluginModules.associate { module ->
            val pluginInfo = checkNotNull(module.commonModuleNode.pluginInfo) {
                "Plugin info must be present for plugin module: ${module.userReadableName}"
            }
            @Suppress("DEPRECATION") // we fall back to the deprecated description for a transition period
            module.source.moduleDir to PluginManifest(
                id = pluginInfo.id,
                description = module.description ?: pluginInfo.description,
                settingsClass = pluginInfo.settingsClass,
            )
        }

        val response = incrementalCache.executeForSerializable(
            key = taskName.id.value,
            inputValues = mapOf(
                "plugins" to plugins.values.joinToString(),
            ),
            inputFiles = plugins.keys.toList(),
        ) {
            runAmperSchemaProcessor(
                projectRoot = projectRoot,
                plugins = plugins,
                processRunner = processRunner,
                jdk = context(executionContext.problemReporter, executionContext.eventSink) {
                    jdkProvider.getDefaultJdk()
                },
            )
        }

        return Result(response)
    }

    class Result(private val plugins: List<PluginDataWithDiagnostics>) : TaskResult {
        fun of(module: AmperModule): PluginDataWithDiagnostics {
            val source = PluginData.Source.Local(module.source.moduleDir)
            return plugins.first { it.pluginData.source == source }
        }
    }

    object TaskName : ProjectTaskName<Result>(
        internalName = "preProcessPlugins",
        operationMoniker = "pre-processing plugins",
    )
}