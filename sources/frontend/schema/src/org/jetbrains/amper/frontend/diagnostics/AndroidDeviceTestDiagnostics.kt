package org.jetbrains.amper.frontend.diagnostics

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LocalModuleDependency
import org.jetbrains.amper.frontend.aomBuilder.dependenciesInAnyAndroidVariant
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.testApplicationId
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

object AndroidTestedAppInDependenciesFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        val testedApp = module.testedApp ?: return
        module.declaredModuleDependencies().filter { it.module == testedApp }.forEach { dependency ->
            problemReporter.reportBundleError(
                source = dependency.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidTestedAppInDependencies,
                messageKey = "android.tested.app.in.dependencies",
                testedApp.userReadableName,
            )
        }
    }
}

object AndroidTestApplicationIdFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        val testedApp = module.testedApp ?: return
        val settings = module.fragments.first { !it.isTest }.settings.android
        val testApplicationId = settings.testApplicationId(module)
        val variantsWithSameId = testedApp.androidVariants.filter { it.applicationId == testApplicationId }
        if (variantsWithSameId.isEmpty()) return

        val origin = if (settings.applicationId == null) settings.namespaceDelegate else settings.applicationIdDelegate
        problemReporter.reportBundleError(
            source = origin.asBuildProblemSource(),
            diagnosticId = FrontendDiagnosticId.AndroidTestApplicationIdOfTestedApp,
            messageKey = "android.test.application.id.of.tested.app",
            testApplicationId,
            variantsWithSameId.joinToString { "`${it.name}`" },
        )
    }
}

object AndroidTestSourcesInTestFolderFactory : AomSingleModuleDiagnosticFactory {
    private val sourceExtensions: Set<String> = ["kt", "java"]

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_TEST) return

        module.fragments.filter { it.isTest }.flatMap { it.sourceRoots }.filter { it.containsSources() }.forEach {
            problemReporter.reportBundleError(
                source = module.commonModuleNode.product.typeDelegate.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidTestSourcesInTestFolder,
                messageKey = "android.test.sources.in.test.folder",
                it.relativeTo(module.source.moduleDir).invariantSeparatorsPathString,
            )
        }
    }

    private fun Path.containsSources(): Boolean = walk().any { it.extension in sourceExtensions }
}

object DependencyOnAndroidTestFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        module.declaredModuleDependencies()
            .filter { it.module.type == ProductType.ANDROID_TEST }
            .forEach { dependency ->
                problemReporter.reportBundleError(
                    source = dependency.asBuildProblemSource(),
                    diagnosticId = FrontendDiagnosticId.DependencyOnAndroidTest,
                    messageKey = "dependency.on.android.test",
                    dependency.module.userReadableName,
                )
            }
    }
}

private fun AmperModule.declaredModuleDependencies(): List<LocalModuleDependency> = fragments
    .flatMap { it.dependenciesInAnyAndroidVariant }
    .filterIsInstance<LocalModuleDependency>()
    .distinctBy { it.trace }
