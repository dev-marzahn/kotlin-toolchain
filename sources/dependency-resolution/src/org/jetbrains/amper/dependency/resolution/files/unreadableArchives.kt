package org.jetbrains.amper.dependency.resolution.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.amper.dependency.resolution.DependencyFileImpl
import org.jetbrains.amper.dependency.resolution.diagnostics.DependencyResolutionDiagnostics.UnreadableArchive
import org.jetbrains.amper.dependency.resolution.diagnostics.asMessage
import java.io.IOException
import java.nio.file.Path
import java.util.zip.ZipFile

private val zipArchiveExtensions: Set<String> = ["jar", "klib", "aar", "zip"]

internal suspend fun DependencyFileImpl.reportUnreadableArchiveInMavenLocal() {
    val archive = mavenLocalPath?.takeIf { extension in zipArchiveExtensions } ?: return
    diagnosticsReporter.remove(UnreadableArchive)
    val failure = withContext(Dispatchers.IO) { failureToOpen(archive) } ?: return
    diagnosticsReporter.addMessage(
        UnreadableArchive.asMessage(archive, dependency, extra = failure.message, exception = failure, preventCaching = true)
    )
}

private fun failureToOpen(archive: Path): IOException? = try {
    ZipFile(archive.toFile()).close()
    null
} catch (e: IOException) {
    e
}
