package org.jetbrains.amper.frontend.diagnostics

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.ProblemReporter
import kotlin.io.path.isRegularFile

object AndroidLintConfigMissingFactory : AomSingleModuleDiagnosticFactory {

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        val androidFragment = module.leafFragments.singleOrNull { it.platform == Platform.ANDROID && !it.isTest } ?: return
        val lint = androidFragment.settings.android.lint
        val config = lint.config ?: return
        if (config.isRegularFile()) return

        context(problemReporter) {
            reportBundleError(
                lint.configDelegate.asBuildProblemSource(),
                FrontendDiagnosticId.AndroidLintConfigMissing,
                "android.lint.config.missing",
                config,
            )
        }
    }
}
