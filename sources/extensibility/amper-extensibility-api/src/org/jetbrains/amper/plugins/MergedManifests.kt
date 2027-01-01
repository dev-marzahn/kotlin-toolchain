package org.jetbrains.amper.plugins

import java.nio.file.Path

/**
 * Use to get the merged manifest of an Android app for each of its variants.
 *
 * With only [from] set, it covers every variant of the app.
 */
@Configurable
interface MergedManifests {
    /**
     * Module to get merged manifests for. The task fails if it isn't an `android/app` module.
     */
    val from: Dependency.Local

    /**
     * Names of the variants to get merged manifests for, like `debug`, `release` or one from `variants` in `module.yaml`.
     * If empty, all variants of the app. The task fails if this list has a variant that the app doesn't have.
     */
    val variants: List<String> get() = emptyList()

    /**
     * The merged manifests, with one element for each requested variant.
     */
    @Provided
    val manifests: List<MergedManifest>
}

/**
 * The merged manifest of one variant of an Android app.
 * Only comes from [MergedManifests.manifests], a plugin can't use it in its own configuration.
 *
 * @see MergedManifests
 */
@Configurable
interface MergedManifest {
    /**
     * Name of the variant that the manifest belongs to.
     */
    @Provided
    val variant: String

    /**
     * The manifest as an XML text file, with the manifests of the variant and of all AAR dependencies merged in.
     */
    @Provided
    val file: Path
}
