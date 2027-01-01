package org.jetbrains.amper.dependency.resolution.trust

import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.Repository
import java.nio.file.Path

interface TrustCheck {
    val keysFingerprint: String

    fun checksGroup(groupId: String): Boolean

    suspend fun check(file: FileToCheck): TrustDecision
}

class FileToCheck(
    val coordinates: MavenCoordinates,
    val name: String,
    val repository: Repository,
    val path: Path,
    val armoredSignature: String?,
)

sealed interface TrustDecision {
    data object Trusted : TrustDecision
    data class Refused(val message: String) : TrustDecision
}
