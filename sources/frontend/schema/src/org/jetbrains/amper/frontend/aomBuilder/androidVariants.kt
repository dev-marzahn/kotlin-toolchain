package org.jetbrains.amper.frontend.aomBuilder

import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.LeafFragment
import org.jetbrains.amper.frontend.Notation
import org.jetbrains.amper.frontend.schema.AndroidSigningEnvironment
import org.jetbrains.amper.frontend.schema.AndroidSigningKey
import org.jetbrains.amper.frontend.schema.AndroidSigningSettings
import org.jetbrains.amper.frontend.schema.AndroidVariantSettings
import org.jetbrains.amper.frontend.schema.AndroidVariantSigningSettings
import org.jetbrains.amper.frontend.schema.Dependency
import org.jetbrains.amper.frontend.schema.Module
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.div

internal val builtInAndroidVariants: List<String> = BuildType.entries.map { it.value }

internal val Module.describedAndroidVariants: Map<String, AndroidVariantSettings>
    get() = variants.orEmpty().mapKeys { it.key.value }

internal fun Map<String, AndroidVariantSettings>.baseOf(variant: String): String? =
    if (variant in builtInAndroidVariants) null else this[variant]?.basedOn

internal val Fragment.dependenciesInAnyAndroidVariant: List<Notation>
    get() = if (this is LeafFragment && !isTest) {
        externalDependencies + module.androidVariants.flatMap { it.dependencies }
    } else {
        externalDependencies
    }

internal fun DefaultModule.buildAndroidVariants(resolveDependency: (Dependency) -> Notation?): List<AndroidVariant> {
    if (type != ProductType.ANDROID_APP) return []
    val appFragment = leafFragments.singleOrNull { !it.isTest } ?: return []

    val builder = AndroidVariantBuilder(
        described = commonModuleNode.describedAndroidVariants,
        moduleDir = source.moduleDir,
        moduleApplicationId = appFragment.settings.android.applicationId,
        releaseSigning = appFragment.settings.android.signing,
        resolveDependency = resolveDependency,
    )
    return builder.buildAll()
}

private class AndroidVariantBuilder(
    private val described: Map<String, AndroidVariantSettings>,
    private val moduleDir: Path,
    private val moduleApplicationId: String?,
    private val releaseSigning: AndroidSigningSettings,
    private val resolveDependency: (Dependency) -> Notation?,
) {
    fun buildAll(): List<AndroidVariant> = (builtInAndroidVariants + described.keys).distinct().mapNotNull(::build)

    private fun build(name: String): AndroidVariant? {
        val lineage = lineage(name)
        val buildType = BuildType.entries.find { it.value == lineage.last() } ?: return null
        val settings = described[name]
        return AndroidVariant(
            name = name,
            buildType = buildType,
            applicationId = moduleApplicationId?.plus(applicationIdSuffix(lineage)),
            dependencies = settings?.dependencies.orEmpty().mapNotNull(resolveDependency),
            forbiddenDependencies = settings?.forbiddenDependencies.orEmpty().mapNotNull(resolveDependency),
            signing = lineage.firstNotNullOfOrNull { described[it]?.signing }?.toVariantSigning()
                ?: defaultSigning(buildType),
        )
    }

    private tailrec fun lineage(variant: String, descendants: List<String> = []): List<String> {
        val lineage = descendants + variant
        val base = described.baseOf(variant)
        return if (base == null || base in lineage) lineage else lineage(base, lineage)
    }

    private fun applicationIdSuffix(lineage: List<String>): String =
        lineage.firstNotNullOfOrNull { described[it]?.applicationIdSuffix }.orEmpty()

    private fun defaultSigning(buildType: BuildType): AndroidSigning = when (buildType) {
        BuildType.Debug -> AndroidSigning.DebugKey
        BuildType.Release -> releaseSigning.toSigning()
    }

    private fun AndroidVariantSigningSettings.toVariantSigning(): AndroidSigning = when (key) {
        AndroidSigningKey.DEBUG -> AndroidSigning.DebugKey
        null -> toSigning()
    }

    private fun AndroidSigningSettings.toSigning(): AndroidSigning =
        if (enabled) environment?.toSigning() ?: keystoreSigning() else AndroidSigning.Unsigned

    private fun AndroidSigningSettings.keystoreSigning() =
        AndroidSigning.Keystore((moduleDir / propertiesFile).normalize())

    private fun AndroidSigningEnvironment.toSigning() =
        AndroidSigning.Environment(storeFile, storePassword, keyAlias, keyPassword)
}
