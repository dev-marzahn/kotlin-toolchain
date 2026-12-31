package org.jetbrains.amper.dependency.resolution.trust

import org.jetbrains.amper.concurrency.withRetry
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.files.readTextWithRetry
import java.nio.file.AccessDeniedException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.writeText

internal const val SIGNATURE_EXTENSION = "asc"

internal class RepositorySignature(val armored: String, val repository: MavenRepository) {

    suspend fun storeBeside(file: Path) {
        writeAtomically(repositoryPath(file), repository.url)
        writeAtomically(signaturePath(file), armored)
    }

    companion object {
        suspend fun readBeside(file: Path): RepositorySignature? {
            val armored = readArmoredSignatureBeside(file) ?: return null
            val url = repositoryPath(file).takeIf { it.exists() }?.readTextWithRetry() ?: return null
            return RepositorySignature(armored, MavenRepository(url))
        }
    }
}

internal suspend fun readArmoredSignatureBeside(file: Path): String? =
    signaturePath(file).takeIf { it.exists() }?.readTextWithRetry()

private fun signaturePath(file: Path) = file.resolveSibling("${file.name}.$SIGNATURE_EXTENSION")

private fun repositoryPath(file: Path) = file.resolveSibling("${file.name}.$SIGNATURE_EXTENSION.repository")

private suspend fun writeAtomically(target: Path, content: String) {
    val temp = createTempFile(target.parent, "~${target.name}")
    try {
        temp.writeText(content)
        withRetry(retryOnException = { it is AccessDeniedException }) {
            temp.moveTo(target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        temp.deleteIfExists()
    }
}
