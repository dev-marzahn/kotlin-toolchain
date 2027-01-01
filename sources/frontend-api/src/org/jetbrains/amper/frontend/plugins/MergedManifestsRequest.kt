package org.jetbrains.amper.frontend.plugins

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.plugins.generated.ShadowMergedManifests

class MergedManifestsRequest(
    val node: ShadowMergedManifests,
    val from: AmperModule,
    val propertyLocation: List<String>,
) {
    val variants: List<AndroidVariant>
        get() = from.androidVariants.filter { node.variants.isEmpty() || it.name in node.variants }

    val missingVariants: List<String>
        get() = node.variants.distinct() - from.androidVariants.map { it.name }.toSet()
}
