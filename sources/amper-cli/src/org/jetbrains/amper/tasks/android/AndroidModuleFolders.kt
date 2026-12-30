package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.util.BuildVariant
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidModuleFolders(moduleDir: Path, qualifier: String = "") {
    val sources: Path = moduleDir / "src$qualifier"
    val manifest: Path = sources / "AndroidManifest.xml"
    val javaResources: Path = moduleDir / "resources$qualifier"
    val androidResources: Path = moduleDir / "res$qualifier"
    val assets: Path = moduleDir / "assets$qualifier"
    val nativeLibraries: Path = moduleDir / "jniLibs$qualifier"

    companion object {
        fun ofVariant(moduleDir: Path, variantName: String) = AndroidModuleFolders(moduleDir, "@$variantName")
    }
}

internal fun AmperModule.foldersOfVariant(variant: BuildVariant?, isTest: Boolean): AndroidModuleFolders? {
    if (isTest) return null
    return androidVariants
        .find { it.name == variant?.name }
        ?.let { AndroidModuleFolders.ofVariant(source.moduleDir, it.name) }
}
