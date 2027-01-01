package org.jetbrains.amper.frontend.aomBuilder.plugins

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.SchemaBundle
import org.jetbrains.amper.frontend.api.TraceablePath
import org.jetbrains.amper.frontend.api.asTraceable
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.asFileBuildProblemSourceOrNull
import org.jetbrains.amper.frontend.plugins.PluginYamlRoot
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.desktopApp
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.MultipleLocationsBuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path
import kotlin.io.path.pathString

context(problemReporter: ProblemReporter)
internal fun PluginYamlRoot.appVersionFileFor(module: AmperModule, taskOutputs: List<Path>): TraceablePath? {
    val file = generated.appVersion?.asTraceable(generated.appVersionDelegate.trace) ?: return null
    if (file.value !in taskOutputs) {
        problemReporter.reportBundleError(
            source = file.asBuildProblemSource(),
            diagnosticId = PluginDiagnosticId.UndeclaredGeneratedDirectoryOutput,
            messageKey = "plugin.generated.app.version.not.an.output",
            file.value.pathString,
        )
        return null
    }
    return file.takeIf { module.isPackagedWithVersion }
}

context(problemReporter: ProblemReporter)
internal fun diagnoseMultipleAppVersions(module: AmperModule) {
    val versionFilesByPlugin = module.tasksFromPlugins
        .mapNotNull { task -> task.appVersionFile?.let { task.pluginId.value to it } }
        .toMap()
    if (versionFilesByPlugin.size < 2) return
    problemReporter.reportBundleError(
        source = MultipleLocationsBuildProblemSource(
            sources = versionFilesByPlugin.values.mapNotNull { it.asFileBuildProblemSourceOrNull() },
            groupingMessage = SchemaBundle.message("plugin.generated.app.version.multiple.grouping"),
        ),
        diagnosticId = PluginDiagnosticId.MultipleAppVersions,
        messageKey = "plugin.generated.app.version.multiple",
        module.userReadableName,
        versionFilesByPlugin.keys.joinToString { "`$it`" },
    )
}

private val AmperModule.isPackagedWithVersion: Boolean
    get() = type == ProductType.ANDROID_APP || desktopApp != null
