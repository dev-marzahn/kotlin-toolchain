package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

private val foldersOfAnApp =
    ["src", "resources", "res", "assets", "jniLibs", "baselineProfiles"] + foldersNotSupportedForVariants

internal fun AmperModule.unknownVariantFolders(): List<String> {
    val knownQualifiers = androidVariants.map { it.name } + aliases.keys + Platform.values.map { it.schemaValue }
    return source.moduleDir.listDirectoryEntries("*@*")
        .filter { it.isDirectory() }
        .map { it.name }
        .filter { it.substringBefore('@') in foldersOfAnApp && it.substringAfter('@') !in knownQualifiers }
        .sorted()
}
