package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule

internal fun AmperModule.unsupportedVariantProperties(): List<UnsupportedVariantPart> =
    androidVariants.flatMap { variant ->
        val properties = mapOf(
            "dependencies" to variant.dependencies,
            "forbiddenDependencies" to variant.forbiddenDependencies,
        )
        properties.filterValues { it.isNotEmpty() }.keys.map { UnsupportedVariantPart(variant.name, it) }
    }
