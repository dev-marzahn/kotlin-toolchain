package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.frontend.plugins.RequestedCompilation
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationType
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.plugins.generated.ShadowSourcesKind
import org.jetbrains.amper.tasks.android.AndroidModuleFolders
import org.jetbrains.amper.tasks.android.foldersOfVariant
import org.jetbrains.amper.util.androidBuildVariants
import java.nio.file.Path

internal fun RequestedCompilation.sourceDirectories(kind: ShadowSourcesKind): List<Path> =
    fragments.flatMap { it.sourceDirectories(kind) } + androidVariantFolders().map { it.sourceDirectory(kind) }

private fun RequestedCompilation.androidVariantFolders(): List<AndroidModuleFolders> {
    if (platform != ShadowPlatform.Android) return []
    return module.androidBuildVariants.mapNotNull {
        module.foldersOfVariant(it, isTest = type == ShadowCompilationType.Test)
    }
}

private fun AndroidModuleFolders.sourceDirectory(kind: ShadowSourcesKind): Path = when (kind) {
    ShadowSourcesKind.KotlinJavaSources -> sources
    ShadowSourcesKind.Resources -> javaResources
}
