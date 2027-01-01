package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LocalPluginModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.api.Traceable
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.plugins.MergedManifestsRequest
import org.jetbrains.amper.frontend.plugins.PlatformClasspathsRequest
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription.ClasspathRequest
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription.CompilationResultRequest
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationArtifactKind
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.DiagnosticId
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.ProblemReporter

internal class MissingBuildResult(
    task: TaskFromPluginDescription,
    result: String,
    propertyLocation: List<String>,
    requestNode: Traceable,
    reason: String,
) : BuildProblem {
    override val source: BuildProblemSource = requestNode.asBuildProblemSource()
    override val level: Level get() = Level.Error
    override val type: BuildProblemType get() = BuildProblemType.InconsistentConfiguration
    override val diagnosticId: DiagnosticId get() = Id

    override val message: String = "The task '${task.backendTaskId.value}' can't get the $result for " +
            "'${task.settingAt(propertyLocation)}', because $reason. ${task.howToAvoidMissingResults}"

    object Id : DiagnosticId
}

internal val CompilationResultRequest.existsInModule: Boolean
    get() = from.hasJvmCode

internal val ClasspathRequest.existsInModules: Boolean
    get() = localDependencies.all { it.hasJvmCode }

context(problemReporter: ProblemReporter)
internal fun TaskFromPluginDescription.failIfBuildResultsAreMissing() {
    val missingResults = missingBuildResults()
    if (missingResults.isEmpty()) return
    missingResults.forEach(problemReporter::reportMessage)
    userReadableError(
        "The task '${backendTaskId.value}' can't run, because the build doesn't have everything it asks for " +
                "(see errors above)"
    )
}

internal fun TaskFromPluginDescription.missingBuildResults(): List<MissingBuildResult> =
    requestedCompilationArtifacts.filterNot { it.existsInModule }.map(::missing) +
            requestedClasspaths.flatMap(::missingIn) +
            requestedPlatformClasspaths.filter { it.missingPlatforms.isNotEmpty() }.map(::missing) +
            requestedMergedManifests.mapNotNull(::missingIn)

private fun TaskFromPluginDescription.missing(request: CompilationResultRequest) = MissingBuildResult(
    task = this,
    result = when (request.node.kind) {
        ShadowCompilationArtifactKind.Jar -> "JVM JAR"
        ShadowCompilationArtifactKind.Classes -> "JVM classes"
    },
    propertyLocation = request.propertyLocation,
    requestNode = request.node,
    reason = request.from.itsOnlyPlatforms,
)

private fun TaskFromPluginDescription.missingIn(request: ClasspathRequest): List<MissingBuildResult> =
    request.localDependencies.filterNot { it.hasJvmCode }.map { module ->
        MissingBuildResult(
            task = this,
            result = "JVM ${request.node.scope.schemaValue} classpath",
            propertyLocation = request.propertyLocation,
            requestNode = request.node,
            reason = module.itsOnlyPlatforms,
        )
    }

private fun TaskFromPluginDescription.missing(request: PlatformClasspathsRequest) = MissingBuildResult(
    task = this,
    result = "compile classpath of ${request.missingPlatforms.joinToString { it.schemaValue }}",
    propertyLocation = request.propertyLocation,
    requestNode = request.node,
    reason = "only code for jvm and android has one, and ${request.from.itsOnlyPlatforms}",
)

private fun TaskFromPluginDescription.missingIn(request: MergedManifestsRequest): MissingBuildResult? {
    val module = request.from
    return when {
        module.type != ProductType.ANDROID_APP -> missing(
            request,
            result = "merged manifest",
            reason = "only modules of the type ${ProductType.ANDROID_APP.value} have one, and the module " +
                    "'${module.userReadableName}' is of the type ${module.type.value}",
        )
        request.missingVariants.isNotEmpty() -> missing(
            request,
            result = "merged manifest of ${request.missingVariants.joinToString()}",
            reason = "the module '${module.userReadableName}' only has these variants: " +
                    module.androidVariants.joinToString { it.name },
        )
        else -> null
    }
}

private fun TaskFromPluginDescription.missing(request: MergedManifestsRequest, result: String, reason: String) =
    MissingBuildResult(
        task = this,
        result = result,
        propertyLocation = request.propertyLocation,
        requestNode = request.node,
        reason = reason,
    )

private val TaskFromPluginDescription.howToAvoidMissingResults: String
    get() {
        val disabling = "Disable the plugin '${pluginId.value}' in the module '${enabledIn.userReadableName}'"
        return when (val source = codeSource) {
            is LocalPluginModule -> "$disabling, or change this setting in its plugin.yaml"
            is PublishedPluginJar -> "$disabling. Only a new version of `${source.coordinates}` can change this setting"
        }
    }

private val AmperModule.hasJvmCode: Boolean
    get() = Platform.JVM in leafPlatforms
