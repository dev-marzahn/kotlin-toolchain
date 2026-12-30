package org.jetbrains.amper.tasks.artifacts

import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.tasks.artifacts.api.ArtifactSelector
import org.jetbrains.amper.tasks.artifacts.api.Quantifier
import org.jetbrains.amper.util.BuildVariant
import java.nio.file.Path
import kotlin.io.path.div

private val variantImportedByIde = BuildVariant.Debug

internal fun AmperBuildOutputRoot.generatedCodeRoot(androidVariant: BuildVariant?): Path =
    if (androidVariant == null || androidVariant == variantImportedByIde) path else path / "variants" / androidVariant.name

internal fun <T : FragmentScopedArtifact, Q : Quantifier> ArtifactSelector<T, Q>.usableIn(
    variant: BuildVariant?,
): ArtifactSelector<T, Q> = copy(
    predicate = { predicate(it) && (it.androidVariant == null || it.androidVariant == variant) },
    description = if (variant == null) description else "$description, usable in Android variant ${variant.name}",
)
