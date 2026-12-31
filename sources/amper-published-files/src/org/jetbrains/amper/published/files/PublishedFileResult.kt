package org.jetbrains.amper.published.files

import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.Repository
import java.nio.file.Path

sealed interface PublishedFileResult {

    data class Fetched(val path: Path) : PublishedFileResult

    sealed interface Failure : PublishedFileResult {
        val coordinates: MavenCoordinates
        val repository: Repository
        val reason: String
    }

    data class NotInRepository(
        override val coordinates: MavenCoordinates,
        override val repository: Repository,
        override val reason: String,
    ) : Failure

    data class RepositoryUnavailable(
        override val coordinates: MavenCoordinates,
        override val repository: Repository,
        override val reason: String,
    ) : Failure

    data class ChecksumNotConfirmed(
        override val coordinates: MavenCoordinates,
        override val repository: Repository,
        override val reason: String,
    ) : Failure

    data class Refused(
        override val coordinates: MavenCoordinates,
        override val repository: Repository,
        override val reason: String,
    ) : Failure
}
