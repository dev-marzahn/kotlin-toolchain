package org.jetbrains.amper.android.packaging

import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.moveTo
import kotlin.io.path.pathString

class LibraryArtifactCache(private val root: Path) {

    suspend fun getOrCreate(
        kind: String,
        libraries: List<Path>,
        settings: List<String>,
        create: suspend (Path) -> Unit,
    ): Path {
        val directory = root / kind
        val artifact = directory / "${fingerprint(libraries, settings)}.zip"
        if (artifact.exists()) return artifact

        val workDirectory = createTempDirectory(directory.createDirectories(), "unfinished")
        try {
            val unfinished = workDirectory / artifact.fileName
            create(unfinished)
            unfinished.moveTo(artifact, overwrite = true)
        } finally {
            workDirectory.deleteRecursively()
        }
        return artifact
    }
}

private fun fingerprint(libraries: List<Path>, settings: List<String>): String {
    val identity = settings + libraries.map { "${it.pathString}|${it.fileSize()}|${it.getLastModifiedTime().toMillis()}" }
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.joinToString("\n").encodeToByteArray())
    return digest.toHexString()
}
