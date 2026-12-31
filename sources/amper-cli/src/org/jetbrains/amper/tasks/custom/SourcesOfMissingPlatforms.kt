package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.api.Traceable
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.plugins.generated.ShadowSourcesKind
import org.jetbrains.amper.frontend.plugins.platformsForPlugins
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.DiagnosticId
import org.jetbrains.amper.problems.reporting.Level

internal class SourcesOfMissingPlatforms(
    task: TaskFromPluginDescription,
    propertyLocation: List<String>,
    requestNode: Traceable,
    kind: ShadowSourcesKind,
    missingPlatforms: List<ShadowPlatform>,
    module: AmperModule,
) : BuildProblem {
    override val source: BuildProblemSource = requestNode.asBuildProblemSource()
    override val level: Level get() = Level.Warning
    override val type: BuildProblemType get() = BuildProblemType.InconsistentConfiguration
    override val diagnosticId: DiagnosticId get() = Id

    override val message: String = "The task '${task.backendTaskId.value}' gets no ${kind.userReadableName} of " +
            "${missingPlatforms.joinToString { it.schemaValue }} for " +
            "'${task.settingAt(propertyLocation)}', because ${module.itsOnlyPlatforms}"

    object Id : DiagnosticId
}

internal fun TaskFromPluginDescription.settingAt(propertyLocation: List<String>): String =
    "tasks.$name.action.${propertyLocation.joinToString(".")}"

internal val AmperModule.itsOnlyPlatforms: String
    get() = "the module '$userReadableName' only has these platforms: " +
            platformsForPlugins.joinToString { it.schemaValue }

internal fun TaskFromPluginDescription.sourcesOfMissingPlatforms(): List<SourcesOfMissingPlatforms> =
    requestedModuleSources.filter { ShadowPlatform.Jvm !in it.from.platformsForPlugins }.map {
        SourcesOfMissingPlatforms(this, it.propertyLocation, it.node, it.node.kind, [ShadowPlatform.Jvm], it.from)
    } + requestedPlatformSources.filter { it.missingPlatforms.isNotEmpty() }.map {
        SourcesOfMissingPlatforms(this, it.propertyLocation, it.node, it.node.kind, it.missingPlatforms, it.from)
    }

private val ShadowSourcesKind.userReadableName: String
    get() = when (this) {
        ShadowSourcesKind.KotlinJavaSources -> "Kotlin and Java sources"
        ShadowSourcesKind.Resources -> "resources"
    }
