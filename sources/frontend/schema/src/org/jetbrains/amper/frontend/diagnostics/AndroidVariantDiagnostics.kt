/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.diagnostics

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.SchemaBundle
import org.jetbrains.amper.frontend.aomBuilder.baseOf
import org.jetbrains.amper.frontend.aomBuilder.builtInAndroidVariants
import org.jetbrains.amper.frontend.aomBuilder.describedAndroidVariants
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.api.isExplicitlySet
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.asFileBuildProblemSource
import org.jetbrains.amper.frontend.contexts.MinimalModule
import org.jetbrains.amper.frontend.contexts.TestCtx
import org.jetbrains.amper.frontend.contexts.platformCtxs
import org.jetbrains.amper.frontend.diagnostics.helpers.visitListProperties
import org.jetbrains.amper.frontend.diagnostics.helpers.visitProperties
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.AndroidVariantSettings
import org.jetbrains.amper.frontend.schema.AndroidVariantSigningSettings
import org.jetbrains.amper.frontend.schema.Module
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.tree.KeyValue
import org.jetbrains.amper.frontend.tree.TreeNode
import org.jetbrains.amper.frontend.tree.visitMappingNodes
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.MultipleLocationsBuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.stdlib.graphs.depthFirstDetectLoops

object AndroidVariantsOutsideAndroidAppFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        val moduleNode = module.commonModuleNode
        if (module.type == ProductType.ANDROID_APP || moduleNode.variants == null) return

        problemReporter.reportBundleError(
            source = moduleNode.variantsDelegate.keyValueTrace.asBuildProblemSource(),
            diagnosticId = FrontendDiagnosticId.AndroidVariantsOutsideAndroidApp,
            messageKey = "android.variants.outside.android.app",
            module.type.schemaValue,
        )
    }
}

object AndroidVariantNameFactory : AomSingleModuleDiagnosticFactory {
    private val folderAndTaskNamePart = Regex("[a-z][a-zA-Z0-9]*")

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_APP) return

        val names = module.commonModuleNode.variants.orEmpty().keys
        val allNames = builtInAndroidVariants + names.map { it.value }
        names.forEach { problemReporter.checkName(it, allNames) }
    }

    private fun ProblemReporter.checkName(name: TraceableString, allNames: List<String>) {
        val sameExceptCase = allNames.find { it != name.value && it.equals(name.value, ignoreCase = true) }
        when {
            !folderAndTaskNamePart.matches(name.value) -> reportName(name, "android.variant.name.invalid")
            name.value.startsWith("test") -> reportName(name, "android.variant.name.starts.with.test")
            isPlatform(name.value) -> reportName(name, "android.variant.name.is.platform")
            sameExceptCase != null -> reportName(name, "android.variant.name.differs.only.in.case", sameExceptCase)
        }
    }

    private fun isPlatform(name: String): Boolean =
        Platform.entries.any { it.schemaValue.equals(name, ignoreCase = true) }

    private fun ProblemReporter.reportName(name: TraceableString, messageKey: String, vararg arguments: String) {
        reportBundleError(
            source = name.asBuildProblemSource(),
            diagnosticId = FrontendDiagnosticId.AndroidVariantNameInvalid,
            messageKey = messageKey,
            name.value,
            *arguments,
        )
    }
}

object AndroidVariantBaseFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_APP) return

        val variants = module.commonModuleNode.variants.orEmpty()
        val allNames = (builtInAndroidVariants + variants.keys.map { it.value }).distinct()
        variants.forEach { [name, settings] -> problemReporter.checkBase(name, settings, allNames) }
        problemReporter.checkLoops(module.commonModuleNode.describedAndroidVariants)
    }

    private fun ProblemReporter.checkBase(
        name: TraceableString,
        settings: AndroidVariantSettings,
        allNames: List<String>,
    ) {
        val base = settings.basedOn
        val isBuiltIn = name.value in builtInAndroidVariants
        when {
            isBuiltIn && base != null -> reportBundleError(
                source = settings.basedOnDelegate.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidVariantBaseNotAllowed,
                messageKey = "android.variant.base.not.allowed",
                name.value,
            )
            !isBuiltIn && base == null -> reportBundleError(
                source = name.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidVariantBaseMissing,
                messageKey = "android.variant.base.missing",
                name.value,
            )
            base != null && base !in allNames -> reportBundleError(
                source = settings.basedOnDelegate.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidVariantBaseUnknown,
                messageKey = "android.variant.base.unknown",
                base,
                (allNames - name.value).joinToString { "`$it`" },
            )
        }
    }

    private fun ProblemReporter.checkLoops(variants: Map<String, AndroidVariantSettings>) {
        val loops = depthFirstDetectLoops(
            roots = variants.keys,
            adjacent = { listOfNotNull(variants.baseOf(it)) },
        )
        loops.forEach { loop ->
            reportBundleError(
                source = MultipleLocationsBuildProblemSource(
                    sources = loop.map { variants.getValue(it).basedOnDelegate.asFileBuildProblemSource() },
                    groupingMessage = SchemaBundle.message("android.variant.base.loop.grouping"),
                ),
                diagnosticId = FrontendDiagnosticId.AndroidVariantBaseLoop,
                messageKey = "android.variant.base.loop",
                (loop + loop.first()).joinToString(" -> ") { "`$it`" },
            )
        }
    }
}

object AndroidVariantApplicationIdSuffixFactory : AomSingleModuleDiagnosticFactory {
    private val validSuffix = Regex("""(\.[a-zA-Z][a-zA-Z0-9_]*)*""")

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_APP) return

        module.commonModuleNode.variants.orEmpty().values.forEach { problemReporter.checkSuffix(it) }
    }

    private fun ProblemReporter.checkSuffix(settings: AndroidVariantSettings) {
        val suffix = settings.applicationIdSuffix ?: return
        if (validSuffix.matches(suffix)) return

        val lacksOnlyTheDot = validSuffix.matches(".$suffix")
        reportBundleError(
            source = settings.applicationIdSuffixDelegate.asBuildProblemSource(),
            diagnosticId = FrontendDiagnosticId.AndroidVariantApplicationIdSuffixInvalid,
            messageKey = if (lacksOnlyTheDot) {
                "android.variant.application.id.suffix.without.dot"
            } else {
                "android.variant.application.id.suffix.invalid"
            },
            suffix,
        )
    }
}

object AndroidVariantSigningFactory : AomSingleModuleDiagnosticFactory {
    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_APP) return

        module.commonModuleNode.variants.orEmpty().values
            .mapNotNull { it.signing }
            .forEach { problemReporter.checkSigning(it) }
    }

    private fun ProblemReporter.checkSigning(signing: AndroidVariantSigningSettings) {
        val setsEnabled = signing.enabledDelegate.isExplicitlySet
        val setsPropertiesFile = signing.propertiesFileDelegate.isExplicitlySet
        val setsEnvironment = signing.environment != null
        when {
            signing.key != null && (setsEnabled || setsPropertiesFile || setsEnvironment) -> reportBundleError(
                source = signing.keyDelegate.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidVariantSigningKeyWithKeystore,
                messageKey = "android.variant.signing.key.with.keystore",
            )
            setsPropertiesFile && !setsEnabled && !setsEnvironment -> reportBundleError(
                source = signing.propertiesFileDelegate.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.AndroidVariantSigningNotEnabled,
                messageKey = "android.variant.signing.not.enabled",
                level = Level.Warning,
            )
        }
    }
}

object AndroidVariantQualifiersFactory : TreeDiagnosticFactory {
    override fun analyze(root: TreeNode, minimalModule: MinimalModule, problemReporter: ProblemReporter) =
        root.visitProperties(Module::class, Module::variants) { variants ->
            variants.value.visitMappingNodes { node ->
                node.children.filter { it.hasOwnPlatformQualifier() }.forEach { problemReporter.reportQualifier(it) }
            }
        }

    private fun KeyValue.hasOwnPlatformQualifier(): Boolean = contexts.platformCtxs().any { it.trace != null }

    private fun ProblemReporter.reportQualifier(property: KeyValue) {
        reportMessage(
            IncorrectSettingsSection(
                prop = property,
                messageKey = "settings.unexpected.platform",
                property.key,
                level = Level.Error,
            )
        )
    }
}

object AndroidVariantTestDependenciesFactory : TreeDiagnosticFactory {
    override fun analyze(root: TreeNode, minimalModule: MinimalModule, problemReporter: ProblemReporter) =
        root.visitListProperties(AndroidVariantSettings::dependencies) { property, dependencies ->
            if (dependencies.contexts.any { it is TestCtx }) {
                problemReporter.reportBundleError(
                    source = property.keyTrace.asBuildProblemSource(),
                    diagnosticId = FrontendDiagnosticId.AndroidVariantTestDependencies,
                    messageKey = "android.variant.test.dependencies",
                )
            }
        }
}
