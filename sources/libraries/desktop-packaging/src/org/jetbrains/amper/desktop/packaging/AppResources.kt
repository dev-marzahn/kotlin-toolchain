package org.jetbrains.amper.desktop.packaging

import kotlinx.serialization.Serializable
import org.jetbrains.amper.serialization.paths.SerializablePath
import org.jetbrains.amper.system.info.SystemInfo
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo
import kotlin.io.path.visitFileTree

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

@Serializable
class AppResource internal constructor(
    val platformFolder: SerializablePath,
    val pathInApp: String,
    val realPath: SerializablePath,
    val isDirectory: Boolean,
)

fun DesktopApp.listAppResources(platform: SystemInfo = SystemInfo.CurrentHost): List<AppResource> {
    val root = appResources ?: return []
    if (!root.isDirectory()) throw DesktopPackagingException("The app resources folder '$root' does not exist")
    return ["common", platform.family.name.lowercase(), platform.familyArch]
        .map { root / it }
        .filter { it.isDirectory() }
        .flatMap { listPlatformFolder(it) }
}

private fun listPlatformFolder(platformFolder: Path): List<AppResource> = buildList {
    platformFolder.visitFileTree(followLinks = true) {
        onPreVisitDirectory { directory, _ ->
            when {
                directory == platformFolder -> FileVisitResult.CONTINUE
                directory.isExcludedByGradle() -> FileVisitResult.SKIP_SUBTREE
                else -> {
                    add(appResource(platformFolder, directory, isDirectory = true))
                    FileVisitResult.CONTINUE
                }
            }
        }
        onVisitFile { file, _ ->
            if (!file.isExcludedByGradle()) add(appResource(platformFolder, file, isDirectory = false))
            FileVisitResult.CONTINUE
        }
        onVisitFileFailed { file, e -> throw unreadableAppResource(file, e) }
    }
}.sortedBy { it.pathInApp }

private fun appResource(platformFolder: Path, path: Path, isDirectory: Boolean): AppResource {
    val realPath = try {
        path.toRealPath()
    } catch (e: NoSuchFileException) {
        throw DesktopPackagingException("The app resource '$path' is a link to a file that does not exist", e)
    } catch (e: IOException) {
        throw unreadableAppResource(path, e)
    }
    return AppResource(platformFolder, path.relativeTo(platformFolder).pathString, realPath, isDirectory)
}

private fun unreadableAppResource(path: Path, cause: IOException) =
    DesktopPackagingException("The app resource '$path' can't be read: $cause", cause)

internal fun AppResource.copyInto(directory: Path) {
    val target = directory / pathInApp
    try {
        if (isDirectory) target.createDirectories() else realPath.copyTo(target)
    } catch (e: FileAlreadyExistsException) {
        throw DesktopPackagingException(
            "The app resource '$pathInApp' is in '$platformFolder' and in a more general folder of '${platformFolder.parent}'",
            e,
        )
    }
}

private fun Path.isExcludedByGradle(): Boolean =
    name in versionControlNames || macosMetadataName.matches(name) || editorTemporaryName.matches(name)
