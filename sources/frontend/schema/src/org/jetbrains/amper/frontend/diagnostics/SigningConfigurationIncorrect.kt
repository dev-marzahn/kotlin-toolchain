/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.diagnostics

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.SchemaBundle
import org.jetbrains.amper.frontend.api.SchemaValueDelegate
import org.jetbrains.amper.frontend.api.isExplicitlySet
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.asFileBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.AndroidSigningSettings
import org.jetbrains.amper.frontend.schema.KeystoreProperty
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.schema.storeFile
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.DiagnosticId
import org.jetbrains.amper.problems.reporting.FileBuildProblemSource
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.stdlib.properties.readProperties
import org.jetbrains.annotations.Nls
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.notExists

abstract class SigningConfigurationIncorrect : AomSingleModuleDiagnosticFactory {

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type == ProductType.ANDROID_APP) {
            module.declaredKeystoreSignings().forEach { analyze(module.source.moduleDir, it, problemReporter) }
        }
    }

    protected abstract fun analyze(moduleDir: Path, declared: DeclaredSigning, problemReporter: ProblemReporter)
}

private fun AmperModule.declaredKeystoreSignings(): List<DeclaredSigning> =
    declaredSignings().filter { it.signing.enabled && it.signing.environment == null }

private fun AmperModule.declaredSignings(): List<DeclaredSigning> {
    val inSettings = fragments
        .filter { !it.isTest && it.platforms == setOf(Platform.ANDROID) }
        .map { it.settings.android }
        .map { DeclaredSigning(it.signing, it.signingDelegate) }
    val inVariants = commonModuleNode.variants.orEmpty().values.mapNotNull { variant ->
        variant.signing?.takeIf { it.key == null }?.let { DeclaredSigning(it, variant.signingDelegate) }
    }
    return inSettings + inVariants
}

class DeclaredSigning(val signing: AndroidSigningSettings, private val signingDelegate: SchemaValueDelegate<*>) {
    val targetProperty: SchemaValueDelegate<*>
        get() = signing.propertiesFileDelegate.takeIf { it.isExplicitlySet } ?: signingDelegate
}

object SigningEnvironmentWithPropertiesFileFactory : AomSingleModuleDiagnosticFactory {

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        if (module.type != ProductType.ANDROID_APP) return

        module.declaredSignings()
            .map { it.signing }
            .filter { it.environment != null && it.propertiesFileDelegate.isExplicitlySet }
            .forEach { problemReporter.reportPropertiesFile(it) }
    }

    private fun ProblemReporter.reportPropertiesFile(signing: AndroidSigningSettings) = reportBundleError(
        source = signing.propertiesFileDelegate.asBuildProblemSource(),
        diagnosticId = FrontendDiagnosticId.SigningEnvironmentWithPropertiesFile,
        messageKey = "android.signing.environment.with.properties.file",
    )
}

object SigningEnabledWithoutPropertiesFileFactory : SigningConfigurationIncorrect() {

    override fun analyze(moduleDir: Path, declared: DeclaredSigning, problemReporter: ProblemReporter) {
        val signing = declared.signing
        val propertiesFile = moduleDir / signing.propertiesFile
        if (propertiesFile.notExists()) {
            problemReporter.reportMessage(
                SigningEnabledWithoutPropertiesFile(
                    declared.targetProperty, propertiesFile
                )
            )
        }
    }

}

object KeystorePropertiesDoesNotContainKeyFactory : SigningConfigurationIncorrect() {

    override fun analyze(moduleDir: Path, declared: DeclaredSigning, problemReporter: ProblemReporter) {
        val signing = declared.signing
        val propertiesFile = moduleDir / signing.propertiesFile
        if (propertiesFile.exists()) {
            val properties = propertiesFile.readProperties()
            for (property in KeystoreProperty.entries.toTypedArray()) {
                if (!properties.containsKey(property.key)) {
                    problemReporter.reportMessage(
                        KeystorePropertiesDoesNotContainKey(
                            declared.targetProperty, property.key, propertiesFile
                        )
                    )
                }
            }
        }
    }

}

object MandatoryFieldInPropertiesFileMustBePresentFactory : SigningConfigurationIncorrect() {

    override fun analyze(moduleDir: Path, declared: DeclaredSigning, problemReporter: ProblemReporter) {
        val signing = declared.signing
        val propertiesFile = moduleDir / signing.propertiesFile
        if (propertiesFile.exists()) {
            val properties = propertiesFile.readProperties()
            val mandatoryFields = setOf(KeystoreProperty.StoreFile.key, KeystoreProperty.KeyAlias.key)
            for (key in mandatoryFields) {
                val value = properties.getProperty(key)
                if (value.isNullOrBlank()) {
                    problemReporter.reportMessage(
                        MandatoryFieldInPropertiesFileMustBePresent(
                            declared.targetProperty, key, propertiesFile
                        )
                    )
                }
            }
        }
    }

}

object KeystoreMustExistFactory : SigningConfigurationIncorrect() {

    override fun analyze(moduleDir: Path, declared: DeclaredSigning, problemReporter: ProblemReporter) {
        val signing = declared.signing
        val propertiesFile = moduleDir / signing.propertiesFile
        if (propertiesFile.exists()) {
            val properties = propertiesFile.readProperties()
            val storeFilePath = properties.storeFile ?: return
            val storeFile = (moduleDir / storeFilePath).normalize().toAbsolutePath()
            if (storeFile.notExists()) {
                problemReporter.reportMessage(
                    KeystoreFileDoesNotExist(
                        declared.targetProperty, Path(storeFilePath)
                    )
                )
            }
        }
    }

}

class SigningEnabledWithoutPropertiesFile(
    val targetProperty: SchemaValueDelegate<*>, val propertiesFilePath: Path
) : BuildProblem {
    override val level: Level = Level.Warning
    override val type: BuildProblemType = BuildProblemType.InconsistentConfiguration
    override val source: FileBuildProblemSource by lazy { targetProperty.asFileBuildProblemSource() }

    override val diagnosticId: DiagnosticId = FrontendDiagnosticId.SigningEnabledWithoutPropertiesFile
    override val message: @Nls String
        get() = SchemaBundle.message(
            messageKey = "keystore.properties.does.not.exist", propertiesFilePath
        )
}

class KeystorePropertiesDoesNotContainKey(
    val targetProperty: SchemaValueDelegate<*>,
    val key: String,
    val propertiesFilePath: Path,
) : BuildProblem {
    override val level: Level = Level.Warning
    override val type: BuildProblemType = BuildProblemType.Generic
    override val source: FileBuildProblemSource by lazy { targetProperty.asFileBuildProblemSource() }

    override val diagnosticId: DiagnosticId = FrontendDiagnosticId.KeystorePropertiesDoesNotContainKey

    override val message: @Nls String
        get() = SchemaBundle.message(
            messageKey = "keystore.properties.key.does.not.exist", propertiesFilePath, key
        )
}

class MandatoryFieldInPropertiesFileMustBePresent(
    val targetProperty: SchemaValueDelegate<*>, val key: String, val propertiesFilePath: Path
) : BuildProblem {
    override val level: Level = Level.Warning
    override val type: BuildProblemType = BuildProblemType.Generic
    override val source: FileBuildProblemSource by lazy { targetProperty.asFileBuildProblemSource() }

    override val diagnosticId: DiagnosticId = FrontendDiagnosticId.MandatoryFieldInPropertiesFileMustBePresent
    override val message: @Nls String
        get() = SchemaBundle.message(
            messageKey = "keystore.properties.value.required", propertiesFilePath, key
        )
}

class KeystoreFileDoesNotExist(
    val targetProperty: SchemaValueDelegate<*>, val keystorePath: Path
) : BuildProblem {
    override val level: Level = Level.Warning
    override val type: BuildProblemType = BuildProblemType.UnresolvedReference
    override val source: FileBuildProblemSource by lazy { targetProperty.asFileBuildProblemSource() }

    override val diagnosticId: DiagnosticId = FrontendDiagnosticId.KeystoreFileDoesNotExist
    override val message: @Nls String
        get() = SchemaBundle.message(
            messageKey = "keystore.properties.file.does.not.exist", keystorePath
        )
}
