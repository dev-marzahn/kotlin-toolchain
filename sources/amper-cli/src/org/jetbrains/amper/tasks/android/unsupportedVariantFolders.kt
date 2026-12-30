package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import kotlin.io.path.div
import kotlin.io.path.isDirectory

private val foldersOfAnApp = [
    "src", "resources", "composeResources", "res", "assets", "jniLibs",
    "test", "testResources", "testComposeResources",
]

internal fun AmperModule.unsupportedVariantFolders(): List<UnsupportedVariantPart> =
    androidVariants.flatMap { variant ->
        foldersOfAnApp
            .map { "$it@${variant.name}" }
            .filter { (source.moduleDir / it).isDirectory() }
            .map { UnsupportedVariantPart(variant.name, it) }
    }
