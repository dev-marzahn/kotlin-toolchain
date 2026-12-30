package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule

internal fun AmperModule.unsupportedVariantProperties(): List<UnsupportedVariantPart> =
    androidVariants
        .filter { it.forbiddenDependencies.isNotEmpty() }
        .map { UnsupportedVariantPart(it.name, "forbiddenDependencies") }
