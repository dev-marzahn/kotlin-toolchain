package org.jetbrains.amper.cli

import org.jetbrains.amper.engine.MaybeBuildTypeAware
import org.jetbrains.amper.engine.ModuleAware
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.tasks.android.androidBuildVariants
import org.jetbrains.amper.tasks.android.apkVariants
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.amper.util.buildVariant
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("org.jetbrains.amper.cli.requestedVariants")

internal fun Collection<AmperModule>.requireVariants(names: Set<String>): Set<BuildVariant> {
    val existing = (BuildVariant.ofBuildTypes + flatMap { it.androidBuildVariants }).distinct()
    return names.flatMapTo(mutableSetOf()) { name ->
        existing.filter { it.name.equals(name, ignoreCase = true) }.ifEmpty {
            userReadableError("Unknown variant '$name'. The variants of the selected modules are: ${existing.formatNames()}")
        }
    }
}

internal fun <T> List<T>.warnAboutModulesWithout(variants: Set<BuildVariant>) where T : ModuleAware, T : MaybeBuildTypeAware {
    val modulesWithoutVariant = filter { it.variant != null }
        .map { it.module }
        .distinct()
        .filter { module -> module.androidBuildVariants.none { it in variants } }
    if (modulesWithoutVariant.isEmpty()) return
    val moduleNames = modulesWithoutVariant.map { it.userReadableName }.sorted().joinToString()
    logger.warn(
        "Modules without the variant ${variants.formatNames()}: $moduleNames. " +
                "Their tasks for other variants run only if another task needs them."
    )
}

internal fun List<AmperModule>.variantsToShow(requestedName: String?): Map<AmperModule, BuildVariant?> {
    if (requestedName == null) return associateWith { it.variantToShowByDefault() }

    val requested = requireVariants(setOf(requestedName))
    val requestedVariants = associateWith { module ->
        module.apkVariants.map { it.buildVariant }.find { it in requested }
    }
    val moduleNames = requestedVariants.filterValues { it == null }.keys.map { it.userReadableName }.sorted()
    if (moduleNames.isNotEmpty()) {
        logger.warn(
            "Explicit -v/--variant argument is ignored for modules without an Android variant '$requestedName': " +
                    moduleNames.joinToString()
        )
    }
    return requestedVariants.mapValues { [module, variant] -> variant ?: module.variantToShowByDefault() }
}

private fun AmperModule.variantToShowByDefault(): BuildVariant? =
    if (commonModuleNode.variants == null) null else BuildVariant.Debug

internal fun Collection<AmperModule>.explainMissingBundles(requested: Set<BuildVariant>): String? {
    val variantsWithoutBundle = filter { it.type == ProductType.ANDROID_APP }
        .flatMap { it.androidBuildVariants }
        .filter { it in requested && it.buildType == BuildType.Debug }
    if (variantsWithoutBundle.isEmpty()) return null
    return "Variants based on 'debug' have no bundle: ${variantsWithoutBundle.formatNames()}. " +
            "Only variants based on 'release' can be packaged."
}

private fun Collection<BuildVariant>.formatNames(): String = map { it.name }.distinct().joinToString()
