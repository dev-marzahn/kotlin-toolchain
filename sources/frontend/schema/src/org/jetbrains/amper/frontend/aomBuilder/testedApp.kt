package org.jetbrains.amper.frontend.aomBuilder

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.diagnostics.FrontendDiagnosticId
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path

context(_: ProblemReporter)
internal fun DefaultModule.resolveTestedApp(
    moduleDir2module: Map<Path, AmperModule>,
    unreadableModuleDirs: Set<Path>,
): AmperModule? {
    if (type != ProductType.ANDROID_TEST) return null
    val path = commonModuleNode.testedApp ?: return null
    val namedModule = moduleDir2module[path]
    return when {
        namedModule == null -> {
            if (path !in unreadableModuleDirs) reportTestedAppMissing()
            null
        }
        namedModule.type != ProductType.ANDROID_APP -> {
            reportTestedAppIsNoApp(namedModule)
            null
        }
        else -> namedModule
    }
}

context(_: ProblemReporter)
private fun DefaultModule.reportTestedAppMissing() = reportBundleError(
    source = commonModuleNode.testedAppDelegate.asBuildProblemSource(),
    diagnosticId = FrontendDiagnosticId.AndroidTestedAppMissing,
    messageKey = "android.tested.app.missing",
)

context(_: ProblemReporter)
private fun DefaultModule.reportTestedAppIsNoApp(namedModule: AmperModule) = reportBundleError(
    source = commonModuleNode.testedAppDelegate.asBuildProblemSource(),
    diagnosticId = FrontendDiagnosticId.AndroidTestedAppIsNoApp,
    messageKey = "android.tested.app.is.no.app",
    namedModule.userReadableName,
    namedModule.type.schemaValue,
)
