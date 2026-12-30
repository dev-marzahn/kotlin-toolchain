package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import kotlin.io.path.div
import kotlin.io.path.isDirectory

internal val foldersNotSupportedForVariants = ["composeResources", "test", "testResources", "testComposeResources"]

internal fun AmperModule.unsupportedVariantFolders(): List<UnsupportedVariantPart> =
    androidVariants.flatMap { variant ->
        foldersNotSupportedForVariants
            .map { "$it@${variant.name}" }
            .filter { (source.moduleDir / it).isDirectory() }
            .map { UnsupportedVariantPart(variant.name, it) }
    }
