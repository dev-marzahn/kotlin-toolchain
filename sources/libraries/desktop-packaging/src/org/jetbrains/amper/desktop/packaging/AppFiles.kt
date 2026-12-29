package org.jetbrains.amper.desktop.packaging

import org.jetbrains.amper.stdlib.hashing.hash
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Path
import kotlin.io.path.CopyActionResult
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.relativeTo

internal const val APP_RESOURCES_FOLDER = "resources"

private val versionControlNames: Set<String> = [
    "CVS", ".cvsignore",
    "SCCS", "vssver.scc",
    ".svn",
    ".git", ".gitattributes", ".gitignore", ".gitmodules",
    ".hg", ".hgignore", ".hgsub", ".hgsubstate", ".hgtags",
    ".bzr", ".bzrignore",
]
private val macosMetadataName = Regex("""\.DS_Store|\._.*""")
private val editorTemporaryName = Regex(""".*~|#.*#|\.#.*|%.*%""")

internal fun DesktopApp.collectFiles(platform: SystemInfo, directory: Path): Path {
    val resources = (directory / APP_RESOURCES_FOLDER).createDirectories()
    appResources?.let { copyAppResources(it, platform, resources) }
    dependencyJars.forEach { copyRuntimeJar(it, platform, directory) }
    return copyRuntimeJar(mainJar, platform, directory)
}

private fun copyRuntimeJar(jar: Path, platform: SystemInfo, directory: Path): Path {
    val target = directory / jar.nameWithContentHash()
    if (jar.isSkikoRuntimeJar()) {
        unpackSkikoRuntime(jar, platform, strippedJar = target)
    } else {
        jar.copyTo(target, overwrite = true)
    }
    return target
}

private fun Path.nameWithContentHash(): String = "$nameWithoutExtension-${hash("MD5").toHexString()}.$extension"

private fun copyAppResources(root: Path, platform: SystemInfo, target: Path) {
    if (!root.isDirectory()) throw DesktopPackagingException("The app resources folder '$root' does not exist")
    val folders = ["common", platform.family.name.lowercase(), platform.familyArch].map { root / it }
    folders.filter { it.isDirectory() }.forEach { folder ->
        try {
            folder.copyToRecursively(target, followLinks = true) { source, destination ->
                if (source.isExcludedByGradle()) {
                    CopyActionResult.SKIP_SUBTREE
                } else {
                    source.copyToIgnoringExistingDirectory(destination, followLinks = true)
                }
            }
        } catch (e: FileAlreadyExistsException) {
            throw DesktopPackagingException(
                "The app resource '${Path(e.file).relativeTo(target)}' is in '$folder' and in a more general folder of '$root'",
                e,
            )
        }
    }
}

private fun Path.isExcludedByGradle(): Boolean =
    name in versionControlNames || macosMetadataName.matches(name) || editorTemporaryName.matches(name)
